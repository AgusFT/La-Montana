#!/usr/bin/python3
"""Mantenimiento nativo de un perfil. Se ejecuta mediante pkexec, nunca desde la web."""
import contextlib
import datetime as dt
import fcntl
import hashlib
import ipaddress
import json
import os
from pathlib import Path
import pwd
import re
import secrets
import shutil
import stat
import subprocess
import sys
import tarfile
import tempfile
import time
import urllib.error
import urllib.request
import uuid

APP = Path(__file__).resolve().parent.parent
BASE = Path('/var/lib/lamontana')
PROFILES = {'Standard': 'standard', 'Desarrollo': 'desarrollo'}


def verify_program():
    manifest = json.loads((APP / 'inventario-programa.json').read_text())
    for name, expected in manifest.items():
        path = APP / name
        if path.is_symlink() or not path.resolve().is_relative_to(APP.resolve()):
            raise ValueError('El programa contiene una ruta no admitida: ' + name)
        with path.open('rb') as f:
            if hashlib.file_digest(f, 'sha256').hexdigest() != expected:
                raise ValueError('Reinstalá el paquete: no coincide la integridad de ' + name)


def run(*args, check=True, timeout=90, **kwargs):
    return subprocess.run([str(a) for a in args], check=check, timeout=timeout,
                          stdout=subprocess.PIPE, stderr=subprocess.PIPE, **kwargs)


def atomic(path, data, mode=0o600):
    path = Path(path)
    if path.is_symlink():
        raise ValueError('La ubicación es un enlace; no se modifica.')
    fd, tmp = tempfile.mkstemp(dir=path.parent, prefix='.pendiente-')
    try:
        with os.fdopen(fd, 'wb') as f:
            os.fchmod(f.fileno(), mode)
            f.write(data if isinstance(data, bytes) else data.encode())
            f.flush()
            os.fsync(f.fileno())
        os.replace(tmp, path)
    finally:
        if os.path.exists(tmp):
            os.unlink(tmp)


def text_properties(values):
    def escape(s):
        return str(s).replace('\\', '\\\\').replace('\n', '\\n').replace('\r', '\\r').replace('=', '\\=').replace(':', '\\:')
    return ''.join(f'{k}={escape(v)}\n' for k, v in values.items())


def native_config(profile, data, previous=None):
    """Los puertos propios nunca toman un clúster PostgreSQL del equipo."""
    offset = 0 if profile == 'Standard' else 100
    config = dict(previous or {})
    config.setdefault('id', str(uuid.uuid4()))
    config.setdefault('token', secrets.token_urlsafe(48))
    config.setdefault('dbPassword', secrets.token_urlsafe(48))
    config['modo'] = profile.upper()
    for key, default in {'webPuerto': 3000, 'puertoInternoWeb': 3001, 'controlPuerto': 18080,
                         'pgPuerto': 15432, 'clamPuerto': 13310, 'smtpPruebaPuerto': 11025,
                         'buzonPuerto': 18025}.items():
        val = str(data.get(key, config.get(key, default + offset)))
        if not val.isdecimal() or not 1024 <= int(val) <= 65535:
            raise ValueError('Puerto no válido: ' + key)
        config[key] = val
    bind = str(data.get('bind', config.get('bind', '127.0.0.1')))
    ip = ipaddress.IPv4Address(bind)
    if ip.is_multicast or ip.is_unspecified:
        raise ValueError('Elegí una dirección IPv4 local concreta.')
    config['bind'] = bind
    for key in ('dominio', 'smtpHost', 'smtpFrom', 'smtpUser', 'smtpPassword'):
        config[key] = str(data.get(key, config.get(key, '')))
        if any(ord(c) < 32 for c in config[key]):
            raise ValueError('Configuración con caracteres de control: ' + key)
    if config['dominio'] and (profile != 'Standard' or not re.fullmatch(r'(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}', config['dominio'])):
        raise ValueError('Dominio no válido.')
    config['smtpPuerto'] = str(data.get('smtpPuerto', config.get('smtpPuerto', '587')))
    if not config['smtpPuerto'].isdecimal() or not 1 <= int(config['smtpPuerto']) <= 65535:
        raise ValueError('Puerto SMTP no válido.')
    for key in ('smtpTls', 'smtpSsl'):
        val = str(data.get(key, config.get(key, 'false'))).lower()
        if val not in ('true', 'false'):
            raise ValueError('Opción SMTP no válida.')
        config[key] = val
    if config['smtpTls'] == config['smtpSsl'] == 'true' or bool(config['smtpUser']) != bool(config['smtpPassword']):
        raise ValueError('Revisá las credenciales y el cifrado SMTP.')
    ports = [config[k] for k in ('controlPuerto', 'pgPuerto', 'clamPuerto')]
    ports.append(config['puertoInternoWeb'] if config['dominio'] else config['webPuerto'])
    if profile == 'Desarrollo':
        ports += [config['smtpPruebaPuerto'], config['buzonPuerto']]
    if len(set(ports)) != len(ports):
        raise ValueError('Hay puertos repetidos en el perfil.')
    return config


def service_unit(profile, https=False):
    name = 'lamontana-' + PROFILES[profile]
    data = BASE / profile
    return f'''[Unit]
Description=La Montaña ({profile})
After=network.target cups.service
[Service]
Type=simple
User={name}
Group={name}
SupplementaryGroups=lp
UMask=0077
ExecStart={APP}/java/bin/java -jar {APP}/supervisor.jar {APP} {data}/datos
Restart=on-failure
RestartSec=10
KillMode=mixed
TimeoutStopSec=120
NoNewPrivileges=yes
ProtectSystem=strict
ProtectHome=yes
ReadWritePaths={data}/datos
PrivateTmp=yes
CapabilityBoundingSet={'CAP_NET_BIND_SERVICE' if https else ''}
AmbientCapabilities={'CAP_NET_BIND_SERVICE' if https else ''}
RestrictSUIDSGID=yes
[Install]
WantedBy=multi-user.target
'''


class Profile:
    def __init__(self, profile):
        if profile not in PROFILES:
            raise ValueError('Perfil no válido.')
        self.profile = profile
        self.home = BASE / profile
        self.data = self.home / 'datos'
        self.user = 'lamontana-' + PROFILES[profile]
        self.unit = self.user + '.service'
        self.config_path = self.home / 'instalacion.json'
        for p in (BASE, self.home, self.data, self.config_path):
            if p.is_symlink():
                raise ValueError('La instalación contiene una ruta enlazada.')

    def config(self):
        return json.loads(self.config_path.read_text())

    def api(self, path, payload=None):
        c = self.config()
        req = urllib.request.Request(f'http://127.0.0.1:{c["controlPuerto"]}/api/instalador/{path}',
            data=None if payload is None else json.dumps(payload).encode(),
            headers={'X-LaMontana-Instalacion': c['token'], 'Content-Type': 'application/json'})
        try:
            with urllib.request.urlopen(req, timeout=20) as response:
                return json.load(response)
        except urllib.error.HTTPError as e:
            body = e.read(65536)
            try:
                message = json.loads(body).get('detail', 'La aplicación rechazó la operación.')
            except (ValueError, AttributeError):
                message = 'La aplicación rechazó la operación.'
            raise ValueError(f'{message} (HTTP {e.code})') from None

    def state(self):
        if not self.config_path.exists():
            return {'instalada': False, 'perfil': self.profile}
        c = self.config()
        state = {'instalada': True, 'perfil': self.profile, 'id': c['id'],
                 'url': 'https://' + c['dominio'] if c['dominio'] else f'http://{c["bind"]}:{c["webPuerto"]}',
                 'activa': run('systemctl', 'is-active', '--quiet', self.unit, check=False).returncode == 0}
        try:
            state.update(self.api('estado'))
        except (OSError, ValueError):
            state['cuentasCompletas'] = False
        return state

    def editable_config(self):
        c = self.config() if self.config_path.exists() else {}
        return {k: v for k, v in c.items() if k not in ("token", "dbPassword")}

    def install(self, request):
        if request.get('aceptaLicencia') is not True:
            raise ValueError('Primero aceptá el acuerdo de licencia mostrado por el asistente.')
        os_release = Path('/etc/os-release').read_text()
        if 'ID=ubuntu\n' not in os_release or 'VERSION_ID="26.04"' not in os_release:
            raise ValueError('Se requiere Ubuntu 26.04 x64.')
        if os.uname().machine != 'x86_64':
            raise ValueError('Se requiere arquitectura x64.')
        verify_program()
        if Path('/var/lib/lamontana-servicios').exists() and any(Path('/var/lib/lamontana-servicios').iterdir()):
            raise ValueError('Hay una instalación histórica con Compose. Revisá sus recursos y puertos antes de preparar la instalación nativa; no se modificó.')
        self.check_unit()
        previous = self.config() if self.config_path.exists() else None
        c = native_config(self.profile, request, previous)
        self.home.mkdir(mode=0o700, parents=True, exist_ok=True)
        if previous and (self.data / 'postgres/PG_VERSION').exists():
            self.backup()
        run("systemctl", "stop", self.unit, check=False, timeout=150)
        try:
            account = pwd.getpwnam(self.user)
            if account.pw_dir != str(self.data) or account.pw_shell != '/usr/sbin/nologin':
                raise ValueError('La cuenta del servicio pertenece a otra instalación.')
        except KeyError:
            run('useradd', '--system', '--user-group', '--home-dir', self.data, '--shell', '/usr/sbin/nologin', self.user)
            account = pwd.getpwnam(self.user)
        # El padre sólo permite atravesar a la cuenta del servicio; las claves no son públicas.
        os.chown(self.home, 0, account.pw_gid)
        os.chmod(self.home, 0o710)
        self.data.mkdir(mode=0o700, exist_ok=True)
        os.chown(self.data, account.pw_uid, account.pw_gid)
        c['version'] = (APP / 'version.txt').read_text().strip()
        atomic(self.config_path, json.dumps(c))
        props = self.data / 'instalacion.properties'
        atomic(props, text_properties(c))
        os.chown(props, account.pw_uid, account.pw_gid)
        agreement = (APP / 'EULA.txt').read_bytes()
        sha = hashlib.sha256(agreement).hexdigest()
        legal = self.home / 'licencias' / sha
        legal.mkdir(parents=True, exist_ok=True, mode=0o700)
        atomic(legal / 'acuerdo.txt', agreement)
        atomic(legal / 'constancia.json', json.dumps({'aceptado': True, 'sha256': sha, 'instalacion': c['id'],
            'instalador': c['version'], 'fecha': dt.datetime.now(dt.timezone.utc).isoformat()}))
        unit = Path('/etc/systemd/system') / self.unit
        if unit.exists() and ('Description=La Montaña (' not in unit.read_text()):
            raise ValueError('Existe una unidad de servicio ajena con ese nombre.')
        atomic(unit, service_unit(self.profile, bool(c['dominio'])), 0o644)
        run('systemctl', 'daemon-reload')
        run('systemctl', 'enable', self.unit)
        run('systemctl', 'restart', self.unit, timeout=150)
        deadline = time.monotonic() + 360
        while time.monotonic() < deadline:
            try:
                self.api('estado')
                return self.state()
            except (OSError, ValueError):
                time.sleep(2)
        raise ValueError('El inicio no terminó. Revisá los registros del perfil y volvé a Reparar.')

    def check_unit(self):
        unit = Path('/etc/systemd/system') / self.unit
        if unit.exists() and ('Description=La Montaña (' not in unit.read_text() or str(self.data) not in unit.read_text()):
            raise ValueError('La unidad de servicio pertenece a otra instalación.')

    def backup(self, restart=True):
        self.check_unit()
        c = self.config()
        was_active = run('systemctl', 'is-active', '--quiet', self.unit, check=False).returncode == 0
        run('systemctl', 'stop', self.unit, check=False, timeout=150)
        if run('systemctl', 'is-active', '--quiet', self.unit, check=False).returncode == 0:
            raise ValueError('No se detuvo el servicio; no se puede crear un respaldo en frío.')
        dest = self.home / 'respaldos'
        dest.mkdir(mode=0o700, exist_ok=True)
        path = dest / (dt.datetime.now(dt.timezone.utc).strftime('%Y%m%dT%H%M%SZ-') + uuid.uuid4().hex + '.tar.gz')
        try:
            with tarfile.open(str(path) + '.tmp', 'w:gz') as tar:
                for item in ('datos', 'instalacion.json', 'licencias'):
                    tar.add(self.home / item, arcname=item, recursive=True)
            os.replace(str(path) + '.tmp', path)
            os.chmod(path, 0o600)
            with path.open('rb') as backup:
                atomic(path.with_suffix('.sha256'), hashlib.file_digest(backup, 'sha256').hexdigest())
        finally:
            if was_active and restart:
                run('systemctl', 'start', self.unit)
        return {'respaldo': path.name, 'instalacion': c['id']}

    def restore(self, name):
        if not re.fullmatch(r'[0-9TZ-]+[a-f0-9]{32}\.tar\.gz', name):
            raise ValueError('Elegí un respaldo del perfil.')
        src = self.home / 'respaldos' / name
        if src.is_symlink() or src.with_suffix('.sha256').is_symlink():
            raise ValueError('El respaldo contiene enlaces no admitidos.')
        with src.open('rb') as backup:
            digest = hashlib.file_digest(backup, 'sha256').hexdigest()
        if digest != src.with_suffix('.sha256').read_text():
            raise ValueError('El respaldo no superó la verificación de integridad.')
        with tarfile.open(src) as tar:
            saved = json.load(tar.extractfile('instalacion.json'))
            if saved['id'] != self.config()['id']:
                raise ValueError('El respaldo pertenece a otra instalación.')
            members = tar.getmembers()
            expanded = sum(m.size for m in members)
            if len(members) > 1000000 or expanded > shutil.disk_usage(self.home).free // 2:
                raise ValueError("No hay espacio seguro para restaurar y conservar la copia anterior.")
            for member in members:
                p = Path(member.name)
                if not p.parts or p.parts[0] not in ('datos', 'instalacion.json', 'licencias') or p.is_absolute() or '..' in p.parts or member.issym() or member.islnk() or not (member.isfile() or member.isdir()):
                    raise ValueError('El respaldo contiene rutas no admitidas.')
        self.backup()
        run('systemctl', 'stop', self.unit, timeout=150)
        staging = Path(tempfile.mkdtemp(prefix='.restaurar-', dir=self.home))
        try:
            with tarfile.open(src) as tar:
                tar.extractall(staging, filter='data')
            # Una identidad nueva impide despachar intentos de impresión del respaldo.
            atomic(staging / 'datos/impresion-restaurada', str(uuid.uuid4()))
            old = self.home / ('datos-anteriores-' + uuid.uuid4().hex)
            os.replace(self.data, old)
            try:
                os.replace(staging / 'datos', self.data)
            except OSError:
                os.replace(old, self.data)
                raise
            account = pwd.getpwnam(self.user)
            for root, dirs, files in os.walk(self.data):
                os.chown(root, account.pw_uid, account.pw_gid)
                # tarfile.data_filter omite el modo de los directorios. PostgreSQL
                # requiere 0700/0750 y los documentos del perfil siguen privados.
                os.chmod(root, 0o700)
                for file in files:
                    os.chown(Path(root) / file, account.pw_uid, account.pw_gid)
                    os.chmod(Path(root) / file, 0o600)
            # Se conservan puertos y secretos vigentes, incluso tras restaurar datos antiguos.
            atomic(self.data / 'instalacion.properties', text_properties(self.config()))
            os.chown(self.data / 'instalacion.properties', account.pw_uid, account.pw_gid)
        finally:
            shutil.rmtree(staging)
        run('systemctl', 'start', self.unit)
        return {'mensaje': 'Respaldo restaurado. Revisá las asociaciones de impresoras antes de reactivarlas.'}

    def uninstall(self, erase=False, confirmation=''):
        if erase and confirmation != 'BORRAR':
            raise ValueError('Escribí BORRAR para eliminar todos los datos del perfil seleccionado.')
        self.check_unit()
        run('systemctl', 'disable', '--now', self.unit, check=False, timeout=150)
        if run('systemctl', 'is-active', '--quiet', self.unit, check=False).returncode == 0:
            raise ValueError('No se detuvo el servicio; se conservan sus archivos.')
        unit = Path('/etc/systemd/system') / self.unit
        if unit.exists():
            if 'Description=La Montaña (' not in unit.read_text():
                raise ValueError('La unidad no pertenece a La Montaña.')
            unit.unlink()
        run('systemctl', 'daemon-reload')
        if erase and self.home.exists():
            if not self.config_path.exists():
                raise ValueError('No se puede identificar la instalación para borrarla.')
            self.config()
            shutil.rmtree(self.home)
        return {'mensaje': 'Perfil desinstalado. ' + ('Se borraron sus datos.' if erase else 'Se conservaron sus datos.')
                + ' El asistente y los controladores compartidos siguen disponibles.'}


def request_file(path, uid):
    fd = os.open(path, os.O_RDONLY | os.O_NOFOLLOW)
    with os.fdopen(fd, 'rb') as f:
        st = os.fstat(f.fileno())
        if not stat.S_ISREG(st.st_mode) or st.st_uid != uid or stat.S_IMODE(st.st_mode) & 0o077 or st.st_size > 65536:
            raise ValueError('La solicitud debe ser un archivo privado del usuario del asistente.')
        data = json.load(f)
    if not isinstance(data, dict):
        raise ValueError('Solicitud inválida.')
    return data


def install_drivers(family):
    folder = APP / 'controladores'
    groups = json.loads((folder / 'grupos.json').read_text())
    if family == 'base' or family not in groups:
        raise ValueError('Elegí una familia del conjunto incluido.')
    jobs = run('/usr/bin/lpstat', '-W', 'not-completed', '-o', check=False)
    if jobs.returncode or jobs.stdout.strip():
        raise ValueError('CUPS no está disponible o hay trabajos pendientes. Resolvelos antes de instalar controladores.')
    if family == 'IPP USB':
        queues = run('/usr/bin/lpstat', '-v').stdout.decode(errors='replace')
        if any(s in queues for s in ('usb://', 'hp:/usb/')):
            raise ValueError('Ya hay colas USB con otro backend. Conservá esa configuración o resolvé su convivencia antes de instalar ipp-usb.')
    hashes = {Path(e['archivo']).name: e['sha256'] for e in json.loads((APP / 'componentes.json').read_text())['archivos'] if e['archivo'].startswith('paquetes/')}
    paths = []
    for name in groups[family]:
        if Path(name).name != name or not name.endswith('.deb'):
            raise ValueError('Inventario de controladores inválido.')
        p = folder / name
        with p.open('rb') as f:
            if p.is_symlink() or hashlib.file_digest(f, 'sha256').hexdigest() != hashes.get(name):
                raise ValueError('La integridad del paquete no coincide: ' + name)
        paths.append(p)
    run('/usr/bin/python3', APP / 'ubuntu/paquetes.py', *paths, timeout=660)
    return {'mensaje': 'Familia preparada. Detectá el equipo y elegí su modelo. No se creó una cola ni se imprimió una prueba.'}


def prepare_update():
    """Invocado por dpkg antes de reemplazar los componentes compartidos."""
    if os.geteuid() != 0:
        raise ValueError('La preparación del paquete requiere administración local.')
    if not BASE.exists():
        return
    with (BASE / '.mantenimiento.lock').open('a') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        for name in PROFILES:
            p = Profile(name)
            if p.config_path.exists():
                p.backup(restart=False)


def main():
    if os.geteuid() != 0 or len(sys.argv) != 2:
        raise ValueError('Ejecutá el mantenimiento desde el asistente local.')
    uid = int(os.environ.get('PKEXEC_UID', os.environ.get('SUDO_UID', '-1')))
    if uid <= 0:
        raise ValueError('No se pudo identificar al usuario del asistente.')
    request = request_file(sys.argv[1], uid)
    p = Profile(request.get('perfil'))
    BASE.mkdir(mode=0o755, exist_ok=True)
    with (BASE / '.mantenimiento.lock').open('a') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        action = request.get('accion')
        if action == 'estado':
            result = p.state()
        elif action == 'controladores':
            result = install_drivers(request['familia'])
        elif action == 'configuracion':
            result = p.editable_config()
        elif action in ('instalar', 'configurar'):
            result = p.install(request)
        elif action == 'propietario':
            result = p.api('cuentas', {'propietario': request['propietario']})
        elif action == 'correo':
            result = p.api('correo', {'destino': request['destino'], 'codigo': request['codigo']})
        elif action == 'respaldar':
            result = p.backup()
        elif action == 'respaldos':
            result = {'respaldos': [x.name for x in sorted((p.home / 'respaldos').glob('*.tar.gz'))]}
        elif action == 'restaurar':
            result = p.restore(request['respaldo'])
        elif action in ('desinstalar', 'borrar'):
            result = p.uninstall(action == 'borrar', request.get('confirmacion', ''))
        else:
            raise ValueError('Operación no admitida.')
    print(json.dumps(result, ensure_ascii=False))


if __name__ == '__main__':
    try:
        main()
    except Exception as e:
        # stderr de programas auxiliares puede contener secretos; no se reenvía.
        print(json.dumps({'error': str(e) if isinstance(e, (ValueError, OSError)) else 'No se completó el mantenimiento. Revisá el estado del servicio.'}))
        sys.exit(1)
