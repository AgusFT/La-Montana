import test from 'node:test';
import assert from 'node:assert/strict';
import { promises as fs } from 'node:fs';
import { createHash } from 'node:crypto';
import os from 'node:os';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
import { gzipSync } from 'node:zlib';
import { install, inventory, removeKnown, cleanData, removeRecoveryFolders } from '../../../nativo/archivos.mjs';

const digest = bytes => createHash('sha256').update(bytes).digest('hex');
const list = records => new Map(Object.entries(records).map(([name,bytes]) => [name,digest(bytes)]));
async function put(base, name, bytes) {
  const file = path.join(base,name);
  await fs.mkdir(path.dirname(file),{recursive:true});
  await fs.writeFile(file,bytes);
}
async function sandbox(t) {
  const root = await fs.mkdtemp(path.join(os.tmpdir(),'montana-instalar-'));
  t.after(()=>fs.rm(root,{recursive:true,force:true}));
  return root;
}

test('conserva datos ajenos en carpeta con espacios y tildes al actualizar, desinstalar y reinstalar', async t => {
  const temp = await sandbox(t);
  const base = path.join(temp,'Sofía López','Aplicación');
  const previous = {'panel.jar':'anterior','pg/servidor.exe':'anterior'};
  const next = {'panel.jar':'nuevo','otro/servidor.exe':'nuevo'};
  const extract = async stage => { for (const [name,bytes] of Object.entries(next)) await put(stage,name,bytes); };
  for (const [name,bytes] of Object.entries(previous)) await put(base,'app/'+name,bytes);
  await put(base,'app/mis archivos/decisión.pdf','acuerdo');
  await put(base,'app/pg/nota.txt','comentario');
  await fs.mkdir(path.join(base,'app/mis carpetas vacías'));
  await put(base,'contrato del usuario.pdf','documento');
  await put(base,'nueva/documento.txt','ajeno');
  await install(base,list(previous),extract);
  assert.equal(await fs.readFile(path.join(base,'app/panel.jar'),'utf8'),'nuevo');
  await assert.rejects(fs.stat(path.join(base,'app/pg/servidor.exe')),{code:'ENOENT'});
  await removeKnown(path.join(base,'app'),list(next));
  for (const [name,expected] of Object.entries({'contrato del usuario.pdf':'documento','nueva/documento.txt':'ajeno',
      'app/mis archivos/decisión.pdf':'acuerdo','app/pg/nota.txt':'comentario'}))
    assert.equal(await fs.readFile(path.join(base,name),'utf8'),expected);
  assert.ok((await fs.stat(path.join(base,'app/mis carpetas vacías'))).isDirectory());
  await install(base,new Map(),extract);
  assert.equal(await fs.readFile(path.join(base,'app/mis archivos/decisión.pdf'),'utf8'),'acuerdo');
  await put(base,'app/panel.jar','copia intervenida');
  await removeKnown(path.join(base,'app'),list(next));
  assert.equal(await fs.readFile(path.join(base,'app/panel.jar'),'utf8'),'copia intervenida');
});

test('una colisión o error de extracción conserva la instalación anterior y se puede reintentar', async t => {
  const base = await sandbox(t);
  const known = list({'panel.jar':'v1'});
  await put(base,'app/panel.jar','v1');
  await put(base,'app/tarifa','propietario');
  await assert.rejects(install(base,known,async stage=>{
    await put(stage,'tarifa','paquete'); await put(stage,'panel.jar','v2');
  }), /archivo personal/);
  await assert.rejects(install(base,known,async stage=>{
    await put(stage,'panel.jar','incompleto'); throw Error('interrupción');
  }),/interrupción/);
  assert.equal(await fs.readFile(path.join(base,'app/panel.jar'),'utf8'),'v1');
  assert.equal(await fs.readFile(path.join(base,'app/tarifa'),'utf8'),'propietario');
  assert.deepEqual(await fs.readdir(base),['app']);
  await install(base,known,stage=>put(stage,'panel.jar','v2'));
  assert.equal(await fs.readFile(path.join(base,'app/panel.jar'),'utf8'),'v2');
});

test('recupera la edición anterior si Windows cerró después de apartar app', async t => {
  const base = await sandbox(t);
  const etapa = '.yg-preparacion-a134bc';
  await put(base,etapa+'-anterior/panel.jar','v1');
  await put(base,etapa+'-anterior/mío','documento');
  await fs.writeFile(path.join(base,'.yg-actualizacion-demo.json'),JSON.stringify({etapa}));
  await install(base,list({'panel.jar':'v1'}),stage=>put(stage,'panel.jar','v2'));
  assert.equal(await fs.readFile(path.join(base,'app/mío'),'utf8'),'documento');
});

test('un enlace no autoriza retirar contenido de otro directorio', async t=>{
  const base=await sandbox(t), expected='documento';
  await put(base,'externa/archivo',expected);
  await put(base,'app/panel.jar','v1');
  await fs.symlink(path.join(base,'externa'),path.join(base,'app/enlace'),'junction');
  await assert.rejects(removeKnown(path.join(base,'app'),list({'enlace/archivo':expected,'panel.jar':'v1'})),/enlace/);
  await assert.rejects(install(base,list({'panel.jar':'v1'}),stage=>put(stage,'panel.jar','v2')),/enlace/);
  assert.equal(await fs.readFile(path.join(base,'externa/archivo'),'utf8'),expected);
  assert.equal(await fs.readFile(path.join(base,'app/panel.jar'),'utf8'),'v1');
});

test('los inventarios de las ediciones publicadas tienen el panel, Node y Java; rechaza rutas externas', async()=>{
  for (const release of ['0.1.5','0.1.6','0.1.7','0.1.8']) {
    const data=await fs.readFile(new URL('../../../nativo/archivos-'+release+'.sha256.gz',import.meta.url));
    const known=inventory(data);
    for (const key of ['panel.jar','node/node.exe','java/bin/javaw.exe']) assert.match(known.get(key),/^[0-9a-f]{64}$/);
  }
  assert.throws(()=>inventory(gzipSync(digest('')+'  ../archivo\n')),/inválido/);
});

test('reparar repone componentes dañados y faltantes y conserva los documentos ajenos', async t => {
  const base = await sandbox(t);
  await put(base, 'app/panel.jar', 'dañado');
  await put(base, 'app/mi pedido.pdf', 'personal');
  const files = {'panel.jar':'original', 'node/node.exe':'distribuido'};
  await install(base, list(files), async stage => {
    for (const [name, bytes] of Object.entries(files)) await put(stage, name, bytes);
  }, 0, true);
  for (const [name, bytes] of Object.entries({...files, 'mi pedido.pdf':'personal'}))
    assert.equal(await fs.readFile(path.join(base,'app',name),'utf8'), bytes);
  assert.deepEqual(await fs.readdir(base), ['app']);
});

test('el retiro de datos se puede reintentar y conserva los archivos ajenos al programa', async t => {
  const base = await sandbox(t);
  for (const name of ['postgres/base/5', 'archivos/factura.pdf', 'correo.db', 'sesion.lock', 'mis notas.txt'])
    await put(base, name, 'ejemplo');
  await cleanData(base,'validar');
  await cleanData(base,'retirar');
  await cleanData(base,'retirar');
  assert.deepEqual((await fs.readdir(base)).sort(), ['mis notas.txt','sesion.lock']);
});

test('la comprobación previa rechaza uniones dentro de los datos antes de retirar archivos', async t => {
  const base = await sandbox(t);
  await put(base, 'externo/cliente.txt', 'ajeno');
  await put(base, 'datos/archivos/propio.pdf', 'propio');
  await fs.symlink(path.join(base,'externo'),path.join(base,'datos/archivos/enlace'),'junction');
  await assert.rejects(cleanData(path.join(base,'datos'),'validar'), /enlace/);
  assert.equal(await fs.readFile(path.join(base,'datos/archivos/propio.pdf'),'utf8'),'propio');
  assert.equal(await fs.readFile(path.join(base,'externo/cliente.txt'),'utf8'),'ajeno');
});

test('permite carpetas de programa compartidas y rechaza solapamientos con los datos y la vigencia', async t => {
  const root = await sandbox(t);
  const local = path.join(root, 'perfil');
  const common = path.join(root, 'ProgramData');
  const script = fileURLToPath(new URL('../../../nativo/archivos.mjs', import.meta.url));
  function check(dir) {
    const result = spawnSync(process.execPath, [script, 'ubicacion', dir, '-'], {
      env: {...process.env, LOCALAPPDATA:local, ProgramData:common}, encoding:'utf8'
    });
    assert.ifError(result.error);
    return result;
  }
  assert.equal(check(path.join(common, 'Taller compartido')).status, 0);
  for (const dir of [path.join(local,'YG-Soluciones','LaMontanaDemo','nativa'),
                     path.join(common,'YG-Soluciones','LaMontanaDemo','vigencia','programa')]) {
    const result = check(dir);
    assert.equal(result.status, 1);
    assert.match(result.stdout, /separada de los datos/);
  }
});

test('un retiro posterior a un corte limpia ambas versiones de la carpeta de recuperación', async t => {
  const root = await sandbox(t);
  const base = path.join(root,'instalacion'), manifests = path.join(root,'inventarios');
  const backup = '.yg-preparacion-test19-anterior';
  for (const [file, bytes] of Object.entries({'panel.jar':'anterior', 'version.txt':'actual', 'mi PDF':'privado'}))
    await put(base,backup+'/'+file,bytes);
  for (const [name,bytes] of [['actual.gz','actual'],['archivos-0.1.8.sha256.gz','anterior']])
    await put(manifests,name,gzipSync(digest(bytes)+'  panel.jar\n'+digest(bytes)+'  version.txt\n'));
  await removeRecoveryFolders(base,manifests);
  assert.deepEqual(await fs.readdir(path.join(base,backup)),['mi PDF']);
});
