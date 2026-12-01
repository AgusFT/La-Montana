#!/usr/bin/python3
"""Asistente de escritorio: las credenciales viajan en un archivo 0600, no en argv."""
import json
import os
from pathlib import Path
import subprocess
import tempfile
import threading
import tkinter as tk
from tkinter import ttk, messagebox, simpledialog
import uuid
import webbrowser

APP = Path(__file__).resolve().parent.parent


def invoke(data):
    fd, name = tempfile.mkstemp(prefix='lamontana-asistente-', suffix='.json')
    try:
        with os.fdopen(fd, 'w') as f:
            os.fchmod(f.fileno(), 0o600)
            json.dump(data, f)
        p = subprocess.run(['pkexec', '/usr/bin/python3', str(APP / 'ubuntu/gestion.py'), name],
                           capture_output=True, text=True, timeout=600)
        try:
            result = json.loads(p.stdout)
        except ValueError:
            raise ValueError('La operación no se completó. Revisá el diálogo de autorización local.') from None
        if p.returncode or 'error' in result:
            raise ValueError(result.get('error', 'No se completó la operación.'))
        return result
    finally:
        os.unlink(name)


class Wizard:
    def __init__(self):
        self.root = tk.Tk()
        self.root.title('La Montaña — Instalación nativa para Ubuntu')
        self.root.geometry('780x680')
        self.profile = tk.StringVar(value='Standard')
        self.state = {}
        self.fields = {}
        self.receipt = None
        self.busy = False
        self.header = ttk.Frame(self.root, padding=16)
        self.header.pack(fill='x')
        ttk.Label(self.header, text='Instalación y mantenimiento de La Montaña', font=('', 15, 'bold')).pack(anchor='w')
        ttk.Label(self.header, text='Servicios nativos de Ubuntu · Los perfiles conservan sus datos por separado').pack(anchor='w')
        row = ttk.Frame(self.header)
        row.pack(fill='x', pady=8)
        ttk.Label(row, text='Perfil:').pack(side='left')
        self.selector = ttk.Combobox(row, textvariable=self.profile, values=['Standard', 'Desarrollo'], state='readonly')
        self.selector.pack(side='left', padx=8)
        self.selector.bind('<<ComboboxSelected>>', lambda _: self.show_menu())
        self.body = ttk.Frame(self.root, padding=16)
        self.body.pack(fill='both', expand=True)
        self.status = tk.StringVar(value='Elegí una operación.')
        ttk.Label(self.root, textvariable=self.status, wraplength=740, padding=16).pack(fill='x')
        self.root.protocol('WM_DELETE_WINDOW', self.close)
        self.show_menu()

    def close(self):
        if self.busy:
            messagebox.showinfo('Mantenimiento en curso', 'Esperá a que finalice la operación del sistema.')
        else:
            self.root.destroy()

    def clear(self):
        for c in self.body.winfo_children():
            c.destroy()
        self.fields = {}

    def entry(self, name, title, value='', secret=False):
        row = ttk.Frame(self.body)
        row.pack(fill='x', pady=3)
        ttk.Label(row, text=title, width=25).pack(side='left')
        v = tk.StringVar(value=value)
        ttk.Entry(row, textvariable=v, show='•' if secret else '').pack(side='left', fill='x', expand=True)
        self.fields[name] = v

    def button(self, text, action):
        ttk.Button(self.body, text=text, command=action).pack(anchor='w', pady=5)

    def execute(self, data, success=None):
        if self.busy:
            return
        self.busy = True
        self.selector.configure(state='disabled')
        data = {'perfil': self.profile.get(), **data}
        self.status.set('Trabajando… El primer inicio incluye preparar PostgreSQL y el antivirus.')
        def work():
            try:
                result = invoke(data)
                self.root.after(0, lambda: done(result, None))
            except Exception as error:
                message = str(error)
                self.root.after(0, lambda: done(None, message))
        def done(result, error):
            self.busy = False
            self.selector.configure(state='readonly')
            if error:
                self.status.set(error)
                messagebox.showerror('La Montaña', error)
                return
            self.status.set(result.get('mensaje', 'Operación completada.'))
            if success:
                success(result)
        threading.Thread(target=work, daemon=True).start()

    def show_menu(self):
        if self.busy:
            return
        self.clear()
        self.button('Instalar, retomar, reparar o actualizar', self.configure)
        self.button('Ver estado y abrir La Montaña', lambda: self.execute({'accion': 'estado'}, self.show_state))
        self.button('Crear el propietario', self.owner)
        self.button('Crear un respaldo del perfil', lambda: self.execute({'accion': 'respaldar'}, lambda r: messagebox.showinfo('Respaldo creado', r['respaldo'])))
        self.button('Restaurar un respaldo del perfil', self.choose_backup)
        self.button('Configurar red y correo', self.configure)
        self.button('Comprobar el correo', self.check_mail)
        self.button('Preparar impresoras y controladores', self.printers)
        self.button('Desinstalar y conservar los datos', lambda: self.remove(False))
        self.button('Desinstalar y borrar todos los datos', lambda: self.remove(True))

    def configure(self):
        self.execute({"accion": "configuracion"}, self.configure_form)

    def configure_form(self, previous):
        self.clear()
        ttk.Label(self.body, text='Instalación nativa: programa compartido y datos privados por perfil.', wraplength=720).pack(anchor='w')
        self.entry('bind', 'Dirección IPv4 de acceso', '127.0.0.1')
        self.entry('webPuerto', 'Puerto web', '3000' if self.profile.get() == 'Standard' else '3100')
        self.entry('dominio', 'Dominio HTTPS (opcional)')
        self.entry('smtpHost', 'Servidor SMTP (opcional)')
        self.entry('smtpPuerto', 'Puerto SMTP', '587')
        self.entry('smtpFrom', 'Correo remitente')
        self.entry('smtpUser', 'Usuario SMTP')
        self.entry('smtpPassword', 'Contraseña SMTP', secret=True)
        for key, value in self.fields.items():
            if key in previous:
                value.set(previous[key])
        tls = tk.BooleanVar(value=previous.get('smtpTls', 'true') == 'true')
        ssl = tk.BooleanVar(value=previous.get('smtpSsl', 'false') == 'true')
        ttk.Checkbutton(self.body, text='SMTP con SSL implícito (alternativa a STARTTLS)', variable=ssl).pack(anchor='w')
        ttk.Checkbutton(self.body, text='SMTP con STARTTLS', variable=tls).pack(anchor='w')
        self.button('Leer el acuerdo de licencia', self.agreement)
        accepted = tk.BooleanVar(value=False)
        ttk.Checkbutton(self.body, text='Leí y acepto el acuerdo de licencia', variable=accepted).pack(anchor='w')
        def install():
            if not accepted.get():
                messagebox.showerror('Acuerdo pendiente', 'Leé y aceptá el acuerdo para continuar.')
                return
            values = {k: v.get() for k, v in self.fields.items()}
            self.execute({'accion': 'instalar', **values, 'smtpTls': str(tls.get()).lower(),
                          'smtpSsl': str(ssl.get()).lower(), 'aceptaLicencia': True}, self.show_state)
        self.button('Instalar / aplicar configuración', install)
        self.button('Volver', self.show_menu)

    def agreement(self):
        win = tk.Toplevel(self.root)
        win.title('Acuerdo de licencia de La Montaña')
        text = tk.Text(win, wrap='word', width=90, height=28)
        text.pack(fill='both', expand=True)
        text.insert('1.0', (APP / 'EULA.txt').read_text())
        text.configure(state='disabled')

    def show_state(self, state):
        self.state = state
        self.receipt = None
        if state.get("id"):
            candidate = Path.home() / ".local/share/LaMontana/Primer acceso" / (state["perfil"] + "-" + state["id"] + ".txt")
            if candidate.is_file() and not candidate.is_symlink():
                self.receipt = candidate
        self.clear()
        if not state.get('instalada'):
            ttk.Label(self.body, text='Este perfil todavía no está instalado.').pack(anchor='w')
        else:
            ttk.Label(self.body, text=f'Perfil: {state["perfil"]}\nDirección: {state["url"]}\nServicio: {"activo" if state["activa"] else "detenido"}', justify='left').pack(anchor='w')
            if state.get('cuentasCompletas'):
                self.button('Abrir La Montaña', self.open_app)
                ttk.Label(self.body, text='El comprobante de primer acceso es personal. Cambiá la contraseña desde Seguridad de la cuenta.', wraplength=700).pack(anchor='w')
            elif state.get('activa'):
                self.button('Crear propietario', self.owner)
        self.button('Volver a mantenimiento', self.show_menu)

    def owner(self):
        self.execute({"accion": "estado"}, self.owner_form)

    def owner_form(self, state):
        self.state = state
        if not state.get("instalada") or not state.get("activa") or state.get("cuentasCompletas"):
            self.show_state(state)
            return
        self.clear()
        for key, label in [('nombre', 'Nombre'), ('apellido', 'Apellido'), ('correo', 'Correo'), ('contrasena', 'Contraseña inicial')]:
            self.entry(key, label, secret=key == 'contrasena')
        ttk.Label(self.body, text='La clave necesita al menos 12 caracteres. Se guardará en tu comprobante personal de primer acceso.', wraplength=700).pack(anchor='w')
        def create():
            values = {k: v.get() for k, v in self.fields.items()}
            values['correo'] = values['correo'].strip().lower()
            if len(values['contrasena']) < 12:
                messagebox.showerror('Contraseña', 'Usá al menos 12 caracteres.')
                return
            root = Path.home() / '.local/share/LaMontana/Primer acceso'
            root.mkdir(parents=True, exist_ok=True, mode=0o700)
            os.chmod(root, 0o700)
            receipt = root / (self.profile.get() + '-' + state['id'] + '.txt')
            content = ('La Montaña — Primer acceso\nCorreo: ' + values['correo'] + '\nContraseña inicial: ' + values['contrasena']
                + '\n\nEste archivo sólo permite leer los datos; editarlo no modifica la cuenta.\n'
                'Después de ingresar podés cambiar la clave desde Seguridad de la cuenta → Cambiar contraseña.\nGuardá este archivo en privado.\n')
            if receipt.is_symlink():
                messagebox.showerror('Comprobante', 'La ubicación contiene un enlace. No se modifica.')
                return
            # Conservar un intento anterior; nunca reemplazar credenciales sin confirmación.
            if receipt.exists():
                receipt.rename(receipt.with_name(receipt.stem + '-pendiente-' + uuid.uuid4().hex + '.txt'))
            with receipt.open('x') as f:
                os.fchmod(f.fileno(), 0o600)
                f.write('ALTA PENDIENTE DE CONFIRMACIÓN\n' + content)
            def created(_):
                self.receipt = receipt
                def confirmed(state):
                    with receipt.open('w') as f:
                        f.write(content + '\nDirección: ' + state['url'] + '/acceso\n')
                    self.show_state(state)
                self.execute({'accion': 'estado'}, confirmed)
            self.execute({'accion': 'propietario', 'propietario': values}, created)
        self.button('Crear propietario y guardar comprobante', create)
        self.button('Volver', self.show_menu)

    def open_app(self):
        webbrowser.open(self.state['url'])
        if self.receipt:
            subprocess.Popen(['xdg-open', str(self.receipt)], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

    def choose_backup(self):
        def choose(result):
            names = result['respaldos']
            if not names:
                messagebox.showinfo('Respaldos', 'No hay respaldos locales del perfil.')
                return
            name = simpledialog.askstring('Restaurar', 'Escribí el nombre del respaldo:\n' + '\n'.join(names[-8:]))
            if name in names and messagebox.askyesno('Restaurar', 'Se creará una copia del estado actual antes de restaurar. ¿Continuar?'):
                self.execute({'accion': 'restaurar', 'respaldo': name})
        self.execute({'accion': 'respaldos'}, choose)

    def check_mail(self):
        target = simpledialog.askstring('Comprobar SMTP', 'Correo donde recibir la comprobación:')
        if target:
            code = uuid.uuid4().hex[:12].upper()
            self.execute({'accion': 'correo', 'destino': target, 'codigo': code},
                lambda _: messagebox.showinfo('Comprobación de correo', 'Recepción confirmada.' if simpledialog.askstring('Código recibido', 'Ingresá el código que llegó por correo:') == code else 'No se confirmó la recepción. Revisá el destinatario, la carpeta de spam y la configuración SMTP.'))

    def printers(self):
        self.clear()
        ttk.Label(self.body, text='IPP de red funciona con CUPS. Para modelos que necesiten un controlador, instalá sólo la familia correspondiente. Los complementos propietarios no están incluidos.', wraplength=700).pack(anchor='w')
        families = json.loads((APP / 'controladores/grupos.json').read_text())
        selected = tk.StringVar(value=next(k for k in families if k != 'base'))
        ttk.Combobox(self.body, textvariable=selected, values=[k for k in families if k != 'base'], state='readonly', width=45).pack(anchor='w', pady=8)
        self.button('Instalar familia incluida (sin Internet)', lambda: self.execute({'accion': 'controladores', 'familia': selected.get()}))
        self.button('Detectar equipo y crear cola', lambda: subprocess.Popen(['/usr/bin/python3', str(APP / 'impresion/preparar.py')]))
        self.button('Volver', self.show_menu)

    def remove(self, erase):
        self.execute({'accion': 'estado'}, lambda state: self.remove_confirmed(erase, state))

    def remove_confirmed(self, erase, state):
        if erase:
            answer = simpledialog.askstring('Borrar todos los datos', 'Se borrarán cuentas, pedidos, archivos, configuración y respaldos locales de ' + self.profile.get() + '.\nEscribí BORRAR para confirmar:')
            if answer != 'BORRAR':
                return
        elif not messagebox.askyesno('Desinstalar', 'Se detendrá el perfil y se conservarán sus datos. ¿Continuar?'):
            return
        def removed(result):
            if erase and state.get('id'):
                receipt = Path.home() / '.local/share/LaMontana/Primer acceso' / (state['perfil'] + '-' + state['id'] + '.txt')
                if receipt.is_file() and not receipt.is_symlink():
                    receipt.unlink()
                self.receipt = None
            self.show_menu()
        self.execute({'accion': 'borrar' if erase else 'desinstalar', 'confirmacion': 'BORRAR' if erase else ''}, removed)


if __name__ == '__main__':
    if os.geteuid() == 0:
        raise SystemExit('Abrí el asistente desde el escritorio de tu usuario, sin sudo.')
    Wizard().root.mainloop()
