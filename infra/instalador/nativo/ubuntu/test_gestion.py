import importlib.util
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from types import SimpleNamespace
import hashlib
import stat
import tarfile
import uuid

spec = importlib.util.spec_from_file_location('gestion', Path(__file__).with_name('gestion.py'))
gestion = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gestion)


class NativeInstallationTest(unittest.TestCase):
    def test_profiles_have_independent_ports_and_repairs_keep_identity(self):
        standard = gestion.native_config('Standard', {})
        dev = gestion.native_config('Desarrollo', {})
        for key in ('webPuerto', 'controlPuerto', 'pgPuerto', 'clamPuerto'):
            self.assertNotEqual(standard[key], dev[key])
        repaired = gestion.native_config('Standard', {'webPuerto': '4567'}, standard)
        for key in ('id', 'token', 'dbPassword'):
            self.assertEqual(standard[key], repaired[key])
        self.assertEqual('4567', repaired['webPuerto'])

    def test_invalid_configuration_cannot_produce_a_runtime(self):
        for data in ({'bind': '0.0.0.0'}, {'bind': '127.0.0.1\nInjected=true'},
                     {'webPuerto': '15432'}, {'webPuerto': '80'}, {'smtpTls': 'true', 'smtpSsl': 'true'},
                     {'smtpHost': 'smtp.local\nDB_PASSWORD=oops'}, {'dominio': 'x.local { shell }'},
                     {'smtpUser': 'owner', 'smtpPassword': ''}):
            with self.subTest(data=data), self.assertRaises(ValueError):
                gestion.native_config('Standard', data)

    def test_privileged_request_rejects_links_public_files_and_wrong_owner(self):
        with tempfile.TemporaryDirectory() as tmp:
            p = Path(tmp) / 'request.json'
            p.write_text(json.dumps({'accion': 'estado', 'perfil': 'Standard'}))
            p.chmod(0o644)
            with self.assertRaises(ValueError):
                gestion.request_file(p, os.getuid())
            p.chmod(0o600)
            self.assertEqual('estado', gestion.request_file(p, os.getuid())['accion'])
            with self.assertRaises(ValueError):
                gestion.request_file(p, os.getuid() + 1)
            link = Path(tmp) / 'link'
            link.symlink_to(p)
            with self.assertRaises(OSError):
                gestion.request_file(link, os.getuid())

    def test_atomic_write_does_not_overwrite_a_symlink_destination(self):
        with tempfile.TemporaryDirectory() as tmp:
            original = Path(tmp) / 'unrelated'
            original.write_text('conservar')
            target = Path(tmp) / 'target'
            target.symlink_to(original)
            with self.assertRaises(ValueError):
                gestion.atomic(target, 'cambio')
            self.assertEqual('conservar', original.read_text())

    def test_restore_recovers_private_postgres_permissions_after_tar_data_filter(self):
        with tempfile.TemporaryDirectory() as tmp, patch.object(gestion, 'BASE', Path(tmp)), patch.object(gestion, 'run'), patch.object(
                gestion.pwd, 'getpwnam', return_value=SimpleNamespace(pw_uid=os.getuid(), pw_gid=os.getgid())):
            p = gestion.Profile('Desarrollo')
            postgres = p.data / 'postgres'
            postgres.mkdir(parents=True, mode=0o700)
            (postgres / 'PG_VERSION').write_text('18')
            identity = str(uuid.uuid4())
            p.config_path.write_text(json.dumps({'id': identity}))
            backups = p.home / 'respaldos'
            backups.mkdir()
            archive = backups / ('20261130T000000Z-' + uuid.uuid4().hex + '.tar.gz')
            with tarfile.open(archive, 'w:gz') as tar:
                tar.add(p.data, arcname='datos')
                tar.add(p.config_path, arcname='instalacion.json')
            archive.with_suffix('.sha256').write_text(hashlib.sha256(archive.read_bytes()).hexdigest())
            with patch.object(p, 'backup'):
                p.restore(archive.name)
            self.assertEqual(0o700, stat.S_IMODE(postgres.stat().st_mode))
            self.assertEqual(0o600, stat.S_IMODE((postgres / 'PG_VERSION').stat().st_mode))
            self.assertTrue((p.data / 'impresion-restaurada').is_file())
            self.assertEqual(identity, p.config()['id'])
            self.assertEqual(1, len(list(p.home.glob('datos-anteriores-*'))))


if __name__ == '__main__':
    unittest.main()
