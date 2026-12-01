#!/usr/bin/python3
"""Preparación local de colas CUPS. Nunca comparte impresoras por Internet."""
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import tkinter as tk
from tkinter import ttk, messagebox
import urllib.parse

HERE = Path(__file__).resolve().parent


def command(*args):
    return subprocess.run(args, capture_output=True, text=True, timeout=60, env={**os.environ, 'LC_ALL': 'C'})


def create(request):
    name = request.get('nombre', '')
    if not re.fullmatch(r'[A-Za-z0-9][A-Za-z0-9_-]{0,63}', name):
        raise ValueError('Nombre de cola inválido.')
    uri = request.get('uri', '')
    if len(uri) > 2048 or any(ord(c) < 32 for c in uri):
        raise ValueError('Dirección de impresora inválida.')
    parsed = urllib.parse.urlsplit(uri)
    if parsed.scheme not in ('usb', 'hp', 'ipp', 'ipps', 'socket') or parsed.username or parsed.password:
        raise ValueError('Elegí una conexión USB o de la red local, sin credenciales en la dirección.')
    # Los dispositivos USB se seleccionan entre los anunciados por el backend local.
    devices = {line.split(None, 1)[1] for line in command('/usr/sbin/lpinfo', '-v').stdout.splitlines() if len(line.split(None, 1)) == 2}
    if parsed.scheme in ('usb', 'hp') and uri not in devices:
        raise ValueError('El dispositivo USB ya no está disponible.')
    if parsed.scheme in ('ipp', 'ipps', 'socket'):
        import ipaddress
        try:
            ip = ipaddress.ip_address(parsed.hostname)
        except ValueError:
            raise ValueError('Indicá la IP local de la impresora, no un servidor de Internet.') from None
        if not (ip.is_private or ip.is_loopback) or ip.is_unspecified or ip.is_multicast:
            raise ValueError('La impresora debe estar en la red local.')
    model = request.get('modelo', '')
    models = {line.split(' ', 1)[0] for line in command('/usr/sbin/lpinfo', '-m').stdout.splitlines()}
    if model != 'everywhere' and model not in models:
        raise ValueError('Ese controlador no está instalado.')
    if model == 'everywhere' and parsed.scheme not in ('ipp', 'ipps'):
        raise ValueError('IPP Everywhere requiere una dirección IPP, también para USB mediante ipp-usb.')
    existing = json.loads(command(str(HERE / 'impresion-local'), 'listar').stdout)
    if any(x['cola'] == name for x in existing):
        raise ValueError('Esa cola ya existe; podés asociarla desde La Montaña. No se reemplazó.')
    result = command('/usr/sbin/lpadmin', '-p', name, '-E', '-v', uri, '-m', model, '-o', 'printer-is-shared=false')
    if result.returncode:
        raise ValueError('CUPS no pudo crear la cola. Revisá el dispositivo y su controlador.')


def gui():
    root = tk.Tk()
    root.title('La Montaña — Preparar impresoras')
    root.geometry('800x390')
    ttk.Label(root, text='Elegí el dispositivo y un controlador compatible con su modelo.', padding=12).pack(anchor='w')
    values = {}
    for key, label in [('nombre', 'Nombre de cola'), ('uri', 'Dispositivo USB / IPP o IP local'), ('modelo', 'Controlador instalado')]:
        ttk.Label(root, text=label).pack(anchor='w', padx=12)
        if key == 'modelo':
            items = ['everywhere'] + command('/usr/sbin/lpinfo', '-m').stdout.splitlines()
            widget = ttk.Combobox(root, values=items, width=100)
            widget.set('everywhere')
        elif key == 'uri':
            items = [line.split(None, 1)[1] for line in command('/usr/sbin/lpinfo', '-v').stdout.splitlines() if len(line.split(None, 1)) == 2]
            widget = ttk.Combobox(root, values=items, width=100)
        else:
            widget = ttk.Entry(root, width=100)
        widget.pack(fill='x', padx=12, pady=4)
        values[key] = widget
    ttk.Label(root, text='La cola quedará local y no se cambiará la impresora predeterminada.\nDespués vinculala con la impresora de su sucursal dentro de La Montaña.', padding=12).pack(anchor='w')
    def save():
        request = {k: v.get() for k, v in values.items()}
        request['modelo'] = request['modelo'].split(' ', 1)[0]
        fd, path = tempfile.mkstemp(prefix='lamontana-impresora-')
        try:
            with os.fdopen(fd, 'w') as f:
                os.fchmod(f.fileno(), 0o600)
                json.dump(request, f)
            p = subprocess.run(['pkexec', '/usr/bin/python3', str(Path(__file__).resolve()), '--crear', path], capture_output=True, text=True, timeout=90)
            if p.returncode:
                messagebox.showerror('Impresora', p.stdout.strip() or 'No se completó la autorización o la instalación.')
            else:
                messagebox.showinfo('Impresora preparada', 'Cola creada. No se envió ninguna página de prueba.')
        finally:
            os.unlink(path)
    ttk.Button(root, text='Crear cola local', command=save).pack(pady=10)
    root.mainloop()


if __name__ == '__main__':
    if len(sys.argv) == 3 and sys.argv[1] == '--crear' and os.geteuid() == 0:
        sys.path.insert(0, str(HERE.parent / 'ubuntu'))
        from gestion import request_file
        try:
            uid = int(os.environ.get('PKEXEC_UID', '-1'))
            if uid <= 0:
                raise ValueError('No se identificó al usuario local.')
            create(request_file(sys.argv[2], uid))
        except Exception as e:
            print(str(e) if isinstance(e, ValueError) else 'No se completó la preparación de la impresora.')
            sys.exit(1)
    elif len(sys.argv) == 1 and os.geteuid() != 0:
        gui()
    else:
        raise SystemExit('Abrí la preparación de impresoras desde el asistente local.')
