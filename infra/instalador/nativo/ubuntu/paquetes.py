#!/usr/bin/python3
"""Entrega DEB local a APT mediante un caché privado, sin adquirir archivos de la red."""
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile


def install_debs(paths):
    if os.geteuid() != 0:
        raise ValueError('La instalación de paquetes requiere administración local.')
    with tempfile.TemporaryDirectory(prefix='lamontana-debs-', dir='/var/tmp') as folder:
        cache = Path(folder)
        cache.chmod(0o755)
        (cache / 'partial').mkdir(mode=0o700)
        pending = []
        for source in paths:
            source = Path(source)
            fields = subprocess.check_output(['dpkg-deb', '-f', source, 'Package', 'Version', 'Architecture'], text=True)
            values = dict(line.split(': ', 1) for line in fields.splitlines())
            if values['Architecture'] not in ('amd64', 'all'):
                raise ValueError('Paquete incompatible con Ubuntu x64: ' + source.name)
            package = values['Package'] + (':amd64' if values['Architecture'] == 'amd64' else '')
            installed = subprocess.run(['dpkg-query', '-W', '-f=${Status}\n${Version}', package], capture_output=True, text=True)
            status = installed.stdout.splitlines()
            if values['Package'] != 'lamontana-nativa' and installed.returncode == 0 and len(status) == 2 and status[0] == 'install ok installed' and subprocess.run(
                    ['dpkg', '--compare-versions', status[1], 'ge', values['Version']]).returncode == 0:
                continue
            name = values['Package'] + '_' + values['Version'].replace(':', '%3a') + '_' + values['Architecture'] + '.deb'
            target = cache / name
            shutil.copyfile(source, target)
            target.chmod(0o644)
            pending.append(str(target))
        if pending:
            subprocess.run(['apt-get', '--no-download', '--no-remove', '--no-install-recommends', '--assume-yes', '--reinstall',
                            '-o', 'Dir::Cache::archives=' + str(cache), 'install', *pending], check=True,
                           env={**os.environ, 'DEBIAN_FRONTEND': 'noninteractive'}, timeout=600)


if __name__ == '__main__':
    try:
        install_debs(sys.argv[1:])
    except subprocess.CalledProcessError as error:
        raise SystemExit(error.returncode) from None
