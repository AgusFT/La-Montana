// El instalador y el desinstalador ejecutan este programa desde su carpeta temporal.
// Los inventarios provienen del EXE. Los archivos ajenos se conservan, incluso dentro de app.
import { createHash } from 'node:crypto';
import { createReadStream, promises as fs } from 'node:fs';
import { spawnSync } from 'node:child_process';
import path from 'node:path';
import { setTimeout as delay } from 'node:timers/promises';
import { gunzipSync } from 'node:zlib';
import { pathToFileURL } from 'node:url';

const exists = async file => {
  try { return await fs.lstat(file); }
  catch (err) { if (err.code !== 'ENOENT') throw err; return null; }
};

async function checksum(file) {
  const hash = createHash('sha256');
  for await (const chunk of createReadStream(file)) hash.update(chunk);
  return hash.digest('hex');
}

export function inventory(bytes) {
  const files = new Map();
  for (const line of gunzipSync(bytes).toString('utf8').split('\n')) {
    if (!line) continue;
    const match = /^([a-f0-9]{64})  ([^\\:\r\n]+)$/.exec(line);
    if (!match || match[2].split('/').some(part => !part || part === '.' || part === '..'))
      throw Error('Inventario de componentes inválido.');
    const key = match[2].toLowerCase();
    if (files.has(key)) throw Error('El instalador tiene dos componentes con el mismo nombre.');
    files.set(key, match[1]);
  }
  return files;
}

async function localDirectory(dir) {
  const base = path.resolve(dir);
  const volume = path.parse(base).root;
  if (base === volume || (process.platform === 'win32' && !/^[a-z]:\\/i.test(base)))
    throw Error('Elegí una carpeta de una unidad local, distinta de la raíz.');
  for (let entry = base; entry !== volume; entry = path.dirname(entry)) {
    const info = await exists(entry);
    if (info && (!info.isDirectory() || info.isSymbolicLink()))
      throw Error('Elegí una carpeta local sin enlaces ni uniones de directorio.');
  }
  return base;
}

async function visit(dir, callback, rel = '') {
  for (const name of await fs.readdir(path.join(dir, rel))) {
    const relative = rel ? rel + '/' + name : name;
    const item = await fs.lstat(path.join(dir, relative));
    if (item.isSymbolicLink() || (!item.isFile() && !item.isDirectory()))
      throw Error('Hay un enlace o archivo especial en los componentes. Movelo y reintentá: ' + relative);
    await callback(relative, item);
    if (item.isDirectory()) await visit(dir, callback, relative);
  }
}

async function removeEmpty(dir) {
  try { await fs.rmdir(dir); }
  catch (err) { if (!['ENOTEMPTY','EEXIST','ENOENT'].includes(err.code)) throw err; }
}

// Solo se elimina una ruta enumerada que conserve el contenido que verificamos.
export async function removeKnown(dir, allowed, directories = new Set()) {
  const info = await exists(dir);
  if (!info) return;
  if (!info.isDirectory() || info.isSymbolicLink()) throw Error('Carpeta de componentes inválida.');
  const entries = [];
  for (const key of allowed.keys()) {
    for (let parent = path.posix.dirname(key); parent !== '.'; parent = path.posix.dirname(parent))
      directories.add(parent);
  }
  await visit(dir, (rel, stat) => entries.push({rel, stat}));
  for (const {rel, stat} of entries.reverse()) {
    const location = path.join(dir, rel);
    if (stat.isDirectory()) {
      if (directories.has(rel.toLowerCase())) await removeEmpty(location);
    }
    else {
      const approved = allowed.get(rel.toLowerCase());
      if (approved) {
        const digest = await checksum(location);
        if (approved === digest || (approved instanceof Set && approved.has(digest))) await fs.unlink(location);
      }
    }
  }
  await removeEmpty(dir);
}

// Windows puede conservar brevemente un identificador abierto después de extraer o cerrar archivos.
async function moveDirectory(source, target) {
  for (let attempt = 0; ; attempt++) {
    try { await fs.rename(source, target); return; }
    catch (err) {
      if (process.platform !== 'win32' || !['EBUSY','EPERM','EACCES'].includes(err.code)) throw err;
      if (attempt === 30 || await exists(target))
        throw Error('Windows mantiene ocupada una carpeta. Cerrá las ventanas que la usan y reintentá: ' + source, {cause:err});
      await delay(500);
    }
  }
}

// Un corte entre las dos versiones puede dejar componentes de cualquiera de las dos.
export async function removeRecoveryFolders(base, manifestDir) {
  if (!(await exists(base))) return;
  const candidates = (await fs.readdir(base)).filter(name => /^\.yg-preparacion-[a-zA-Z0-9]{6}(-anterior)?$/.test(name));
  if (!candidates.length) return;
  const hashes = new Map();
  for (const name of await fs.readdir(manifestDir)) {
    if (name !== 'actual.gz' && !/^archivos-0\.1\.[5-8]\.sha256\.gz$/.test(name)) continue;
    for (const [key, digest] of inventory(await fs.readFile(path.join(manifestDir,name)))) {
      if (!hashes.has(key)) hashes.set(key,new Set());
      hashes.get(key).add(digest);
    }
  }
  for (const name of candidates) await removeKnown(path.join(base,name),hashes);
}

const journalName = '.yg-actualizacion-demo.json';
async function recover(base) {
  const journal = path.join(base, journalName);
  const info = await exists(journal);
  if (!info) return;
  if (!info.isFile() || info.size > 250) throw Error('Hay un archivo ajeno en la ubicación del registro de instalación.');
  const id = JSON.parse(await fs.readFile(journal, 'utf8')).etapa;
  if (!/^\.yg-preparacion-[a-zA-Z0-9]{6}$/.test(id)) throw Error('El registro de instalación es inválido.');
  const backup = path.join(base, id + '-anterior');
  const app = path.join(base, 'app');
  const previous = await exists(backup);
  if (!(await exists(app)) && previous?.isDirectory() && !previous.isSymbolicLink()) await moveDirectory(backup, app);
  // Las carpetas de una operación interrumpida pueden incluir archivos del usuario.
  // Nunca se borran automáticamente a partir del nombre guardado en el registro.
  await fs.unlink(journal);
}

export async function install(base, old, extract, requiredBytes = 0, repair = false) {
  base = await localDirectory(base);
  await fs.mkdir(base, {recursive:true});
  const space = await fs.statfs(base);
  if (space.bavail * space.bsize < requiredBytes) throw Error('No hay espacio suficiente en la unidad elegida.');
  await recover(base);
  const app = path.join(base, 'app');
  const prior = await exists(app);
  if (prior && (!prior.isDirectory() || prior.isSymbolicLink())) throw Error('El destino app ya está ocupado.');
  if (!old.size && await exists(path.join(base,'Desinstalar.exe')))
    throw Error('Hay otro desinstalador en esta carpeta. Elegí una carpeta nueva.');
  const stage = await fs.mkdtemp(path.join(base,'.yg-preparacion-'));
  const backup = stage + '-anterior';
  const journal = path.join(base,journalName);
  let activated = false;
  const preserved = new Map(old);
  const copiedDirectories = new Set();
  try {
    await extract(stage);
    if (prior) {
      await visit(app, async (rel, stat) => {
        const source = path.join(app,rel), target = path.join(stage,rel);
        if (stat.isDirectory()) {
          await fs.mkdir(target,{recursive:true});
          copiedDirectories.add(rel.toLowerCase());
          return;
        }
        const digest = await checksum(source);
        const key = rel.toLowerCase();
        if (old.get(key) === digest) return;
        // En reparación las rutas inventariadas pertenecen al programa. Una ruta nueva
        // que coincida con un documento del usuario sigue siendo una colisión.
        if (repair && old.has(key) && await exists(target)) {
          preserved.set(key, digest);
          return;
        }
        const occupied = await exists(target);
        if (occupied) {
          if (!occupied.isFile() || await checksum(target) !== digest)
            throw Error('Un archivo personal ocupa el lugar de un componente. Movelo y reintentá: ' + rel);
        } else await fs.copyFile(source,target,fs.constants.COPYFILE_EXCL);
        preserved.set(key,digest);
      });
    }
    if (await exists(backup)) throw Error('Ya existe la carpeta de recuperación.');
    await fs.writeFile(journal, JSON.stringify({etapa:path.basename(stage)}), {flag:'wx'});
    if (prior) await moveDirectory(app,backup);
    try { await moveDirectory(stage,app); activated = true; }
    catch (err) { if (prior) await moveDirectory(backup,app); throw err; }
    await fs.unlink(journal);
  } finally {
    if (!activated) await fs.rm(stage,{recursive:true,force:true,maxRetries:5,retryDelay:200});
  }
  if (prior) {
    await removeKnown(backup,preserved,copiedDirectories);
  }
}

// El perfil también puede contener documentos que el usuario guardó junto a la demo.
const dataFolders = new Set(['postgres', 'archivos', 'imagenes-web', 'entrada', 'registros', 'firmas', 'freshclam']);
const dataFiles = new Set(['.yg-demo-programa', 'postgres.key', 'sesion.lock', 'cerrar', 'mostrar', 'clamd.conf',
  'correo.db', 'correo.db-shm', 'correo.db-wal', 'correo.db-journal',
  'unidad-postgres-programa.txt', 'unidad-postgres-datos.txt',
  ...['frontend', 'backend', 'correo', 'antivirus'].map(service => service + '.pid')]);

export async function cleanData(dir, action) {
  await localDirectory(dir);
  if (!(await exists(dir))) return;
  for (const name of await fs.readdir(dir)) {
    const file = path.join(dir, name);
    const stat = await fs.lstat(file);
    const folder = dataFolders.has(name) || /^(pg-nuevo-|validar-cvd-)\d+$/.test(name);
    const managed = dataFiles.has(name) || /^(frontend|backend|correo|antivirus|unidad-pg)-\d+\.tmp$/.test(name);
    if (!folder && !managed) continue;
    if (stat.isSymbolicLink() || (folder ? !stat.isDirectory() : !stat.isFile()))
      throw Error('Revisá el enlace o archivo inesperado antes de continuar: ' + file);
    if (folder && action === 'validar') await visit(file, () => {});
    if (action === 'retirar') {
      if (folder) await fs.rm(file, {recursive:true});
      else if (name !== 'sesion.lock' && name !== '.yg-demo-programa') await fs.unlink(file);
    }
  }
}

function contains(directory, target) {
  const rel = path.relative(directory, target);
  return rel === '' || (rel !== '..' && !rel.startsWith('..' + path.sep) && !path.isAbsolute(rel));
}

async function run([action, root, activeManifest, zip, size]) {
  const known = activeManifest === '-' ? new Map() : inventory(await fs.readFile(activeManifest));
  const data = path.join(process.env.LOCALAPPDATA, 'YG-Soluciones', 'LaMontanaDemo', 'nativa');
  if (root !== '-') {
    const base = await localDirectory(root);
    const app = path.join(base, 'app');
    const trial = path.join(process.env.ProgramData, 'YG-Soluciones', 'LaMontanaDemo', 'vigencia');
    if ([data, trial].some(dir => contains(dir, base) || contains(app, dir)))
      throw Error('Elegí una carpeta de programa separada de los datos y de la vigencia.');
    if (await exists(app)) await localDirectory(app);
    if (action === 'reconocer') {
      for (const name of ['panel.jar', 'montana.png', 'node/node.exe', 'backend.jar']) {
        const file = path.join(app,name);
        await localDirectory(path.dirname(file));
        if ((await exists(file))?.isFile() && await checksum(file) === known.get(name)) return;
      }
      throw Error('La ubicación recuperada no contiene componentes reconocibles de esta edición.');
    }
    if (action === 'retirar') {
      await recover(base);
      await removeKnown(app, known);
      if (known.size) await removeRecoveryFolders(base, path.dirname(activeManifest));
    }
  }
  if (['ubicacion','validar','retirar'].includes(action)) return cleanData(data, action);
  if (action !== 'instalar') throw Error('Operación desconocida.');
  await install(root, known, async stage => {
    const tar = path.join(process.env.SystemRoot, 'System32','tar.exe');
    const result = spawnSync(tar, ['-xf', zip, '-C', stage], {stdio:'inherit',windowsHide:true});
    if (result.error || result.status !== 0) throw Error('Windows no pudo extraer los componentes.');
    if (!(await exists(path.join(stage,'panel.jar')))?.isFile()) throw Error('Falta el panel de la demo.');
  },Number(size),known.size > 0);
  if (known.size) await removeRecoveryFolders(root, path.dirname(activeManifest));
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  run(process.argv.slice(2)).catch(err => {
    const message = ['EBUSY','EPERM','EACCES'].includes(err.code)
      ? 'Windows mantiene un archivo en uso o restringe el acceso. Cerralo o revisá sus permisos y volvé a intentar. ' + (err.path || '')
      : err.message;
    console.log(message);
    process.exitCode = 1;
  });
}
