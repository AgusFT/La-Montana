#!/usr/bin/env python3
"""Construye el DEB y su entrega offline usando exclusivamente insumos verificados."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tarfile
import tempfile

HERE = Path(__file__).resolve().parent
NATIVE = HERE.parent
REPO = NATIVE.parents[2]
VERSION = '0.4.0'


def sha(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()


def verify(inputs):
    manifest = json.loads((inputs / 'componentes.json').read_text())
    if manifest.get('plataforma') != 'ubuntu-26.04-x64':
        raise ValueError('Los insumos deben corresponder a Ubuntu 26.04 x64.')
    for entry in manifest['archivos']:
        name = entry['archivo']
        p = inputs / name
        if p.is_symlink() or not p.resolve().is_relative_to(inputs.resolve()) or sha(p) != entry['sha256']:
            raise ValueError('No coincide la integridad de ' + name)
        if not entry.get('origen') or not entry.get('licencia'):
            raise ValueError('Falta el origen o la licencia de ' + name)
        if name.endswith('.deb'):
            architecture = subprocess.check_output(['dpkg-deb', '-f', p, 'Architecture'], text=True).strip()
            if architecture not in ('amd64', 'all'):
                raise ValueError('Arquitectura no admitida en el conjunto x64: ' + name)
    listed = {e['archivo'] for e in manifest['archivos']}
    actual = {p.relative_to(inputs).as_posix() for p in inputs.rglob('*') if p.is_file() and p.name != 'componentes.json'}
    if actual != listed:
        raise ValueError('Hay archivos fuera del inventario o falta algún insumo.')
    return manifest


def build(inputs, output):
    manifest = verify(inputs)
    if output.exists():
        raise FileExistsError('La carpeta de entrega debe ser nueva.')
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output.parent, prefix='.ubuntu-nativo-') as tmp:
        tmp = Path(tmp)
        package = tmp / 'deb'
        app = package / 'opt/lamontana'
        app.mkdir(parents=True)
        for name in ('java', 'node', 'pg', 'clamav', 'correo', 'caddy', 'firmas', 'avisos'):
            shutil.copytree(inputs / name, app / name)
        shutil.copytree(inputs / 'paquetes', app / 'controladores')
        for name in ('java/bin/java', 'node/node', 'pg/bin/postgres', 'pg/bin/pg_ctl', 'pg/bin/initdb', 'clamav/clamd', 'correo/mailpit', 'caddy/caddy'):
            p = app / name
            if not p.is_file():
                raise ValueError('Falta el componente nativo ' + name)
            p.chmod(p.stat().st_mode | 0o555)
        java = Path(os.environ['JAVA_HOME']) / 'bin'
        classes = tmp / 'classes'
        classes.mkdir()
        subprocess.run([java / 'javac', '--release', '17', '-encoding', 'UTF-8', '-d', classes,
                        *sorted((NATIVE / 'java').glob('*.java'))], check=True)
        subprocess.run([java / 'jar', 'cfe', app / 'supervisor.jar', 'SupervisorWindows', '-C', classes, '.'], check=True)
        shutil.copyfile(REPO / 'backend/target/lamontana.jar', app / 'backend.jar')
        import importlib.util
        spec = importlib.util.spec_from_file_location('empaquetado_nativo', NATIVE / 'crear.py')
        shared = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(shared)
        shared.frontend(app, inputs, windows=False)
        (app / 'version.txt').write_text(VERSION + '\n')
        shutil.copytree(HERE, app / 'ubuntu', ignore=shutil.ignore_patterns('crear.py', '__pycache__', '*test*'))
        shutil.copytree(NATIVE / 'impresion', app / 'impresion', ignore=shutil.ignore_patterns('*.c', '*.h', '__pycache__'))
        helper = inputs / 'impresion-local'
        shutil.copyfile(helper, app / 'impresion/impresion-local')
        (app / 'impresion/impresion-local').chmod(0o755)
        for name in ('EULA.txt', 'AVISOS-TERCEROS.txt'):
            shutil.copyfile(NATIVE / name, app / name)
        (app / 'docs').mkdir()
        for name in ('impresion-local.md', 'compatibilidad-impresoras.md'):
            shutil.copyfile(REPO / 'docs' / name, app / 'docs' / name)
        (app / 'componentes.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2))
        inventory = {p.relative_to(app).as_posix(): sha(p) for p in sorted(app.rglob('*')) if p.is_file()}
        (app / 'inventario-programa.json').write_text(json.dumps(inventory, sort_keys=True))
        control = package / 'DEBIAN'
        control.mkdir()
        preinst = control / 'preinst'
        preinst.write_text('''#!/bin/sh
set -eu
if [ -f /opt/lamontana/ubuntu/gestion.py ]; then
 /usr/bin/python3 -c 'import sys; sys.path.insert(0,"/opt/lamontana/ubuntu"); import gestion; gestion.prepare_update()'
fi
''')
        preinst.chmod(0o755)
        dependencies = manifest['paquetesRequeridos']
        if not dependencies or any(not __import__('re').fullmatch(r'[a-z0-9][a-z0-9+.-]+', x) for x in dependencies):
            raise ValueError('Lista de paquetes de Ubuntu inválida.')
        (control / 'control').write_text(f'''Package: lamontana-nativa
Version: {VERSION}
Architecture: amd64
Maintainer: YG Soluciones
Depends: {', '.join(dependencies)}
Installed-Size: {sum(p.stat().st_size for p in app.rglob('*') if p.is_file()) // 1024}
Description: Instalación y mantenimiento nativo de La Montaña
 Incluye servicios locales y soporte de impresión para Ubuntu 26.04.
''')
        # dpkg no inicia perfiles ni crea usuarios/pedidos: lo hace el asistente con elección explícita.
        bin_dir = package / 'usr/bin'
        bin_dir.mkdir(parents=True)
        launcher = bin_dir / 'lamontana-instalar'
        launcher.write_text('#!/bin/sh\nexec /usr/bin/python3 /opt/lamontana/ubuntu/asistente.py "$@"\n')
        launcher.chmod(0o755)
        desktop = package / 'usr/share/applications'
        desktop.mkdir(parents=True)
        (desktop / 'lamontana.desktop').write_text('''[Desktop Entry]
Type=Application
Name=La Montaña — Instalación y mantenimiento
Exec=/usr/bin/lamontana-instalar
Terminal=false
Categories=Office;
''')
        ready = tmp / 'entrega'
        ready.mkdir()
        deb = ready / f'LaMontana-{VERSION}-Ubuntu26.04-x64.deb'
        subprocess.run(['dpkg-deb', '--root-owner-group', '-Zxz', '-z3', '--build', package, deb], check=True,
                       env={**os.environ, 'DPKG_DEB_THREADS_MAX': '2'})
        shutil.copytree(inputs / 'paquetes', ready / 'paquetes')
        shutil.copyfile(HERE / 'paquetes.py', ready / 'instalar-paquetes.py')
        install = ready / 'instalar.sh'
        install.write_text('''#!/bin/bash
set -euo pipefail
cd -- "$(dirname -- "$0")"
sha256sum --check SHA256SUMS
# Sólo las dependencias base. Las familias de impresoras se eligen desde mantenimiento.
mapfile -t base < <(/usr/bin/python3 -c 'import json; print("\\n".join("./paquetes/"+p for p in json.load(open("paquetes/grupos.json"))["base"]))')
sudo /usr/bin/python3 ./instalar-paquetes.py "${base[@]}" ./LaMontana-*-Ubuntu26.04-x64.deb
exec /usr/bin/lamontana-instalar
''')
        install.chmod(0o755)
        files = sorted(p for p in ready.rglob('*') if p.is_file())
        (ready / 'SHA256SUMS').write_text(''.join(sha(p) + '  ' + p.relative_to(ready).as_posix() + '\n' for p in files))
        (ready / 'LEEME.txt').write_text('Instalación nativa de Ubuntu 26.04 x64\n\nExtraé esta carpeta y ejecutá ./instalar.sh desde tu usuario de escritorio.\n'
            'Los paquetes incluidos permiten resolver las dependencias sin Internet.\nEl asistente solicitará autorización local para preparar el perfil.\n'
            'No se instala Docker. No se crean clientes, pedidos ni cuentas de prueba.\n')
        ready.rename(output)
    print(output)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('insumos', type=Path)
    parser.add_argument('salida', type=Path)
    args = parser.parse_args()
    build(args.insumos.resolve(), args.salida.resolve())
