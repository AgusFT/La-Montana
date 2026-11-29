const {test} = require('node:test');
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const Module = require('node:module');
const ts = require('typescript');

function source(path, dependencies = {}) {
  const loaded = new Module(path, module);
  loaded.filename = path;
  loaded.require = id => Object.hasOwn(dependencies, id) ? dependencies[id] : require(id);
  const js = ts.transpileModule(readFileSync(path, 'utf8'), {compilerOptions: {
    module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022, jsx: ts.JsxEmit.ReactJSX,
  }}).outputText;
  loaded._compile(js, path);
  return loaded.exports;
}
const id = '12345678-1234-4123-8123-456789abcdef';
const roles = source('src/lib/roles.ts');
const organization = source('src/lib/organization-types.ts');
const links = source('src/lib/storefront-card.ts', {'./roles': roles, './organization-types': organization});

test('solo un UUID único continúa al panel cliente tras autenticar', () => {
  const customer = {rol:'CLIENTE', debeCambiarContrasena:false};
  assert.equal(links.accessDestination(customer, id.toUpperCase()), '/cliente/cotizaciones/nueva?ficha='+id);
  for (const invalid of [undefined, [id], '/administracion', '//example.test', 'https://example.test', id+'?siguiente=x']) {
    assert.equal(links.accessDestination(customer, invalid), '/cliente');
    assert.equal(links.cardPath('/registro', invalid), '/registro');
  }
  assert.equal(links.accessDestination({...customer,debeCambiarContrasena:true}, id), '/cuenta/seguridad');
  assert.equal(links.accessDestination({...customer,rol:'ADMIN_ADMIN'}, id), '/administracion');
  assert.equal(links.accessDestination({...customer,rol:'EMPLEADO'}, id), '/operacion');
  assert.equal(links.cardPath('/registro', id), '/registro?ficha='+id);
  assert.equal(links.cardPath('/acceso', id), '/acceso?ficha='+id);
});

test('solo las fichas visibles de la sección pública de catálogo pueden retomarse', async () => {
  const card = {codigo:id, nombre:'Encuadernación', visible:true};
  let site, reads = 0;
  const {getPublishedCard} = source('src/lib/published-card.ts', {
    'server-only':{}, './storefront-card':links, './website-server':{getPublicWebsite:async () => {reads++;return site;}},
  });
  assert.equal(await getPublishedCard('foo'), null); assert.equal(reads, 0);
  site = null; assert.equal(await getPublishedCard(id), null);
  site = {contenido:{secciones:['PORTADA'],fichas:[card]}}; assert.equal(await getPublishedCard(id), null);
  site.contenido.secciones.push('CATALOGO');
  assert.equal(await getPublishedCard(id.toUpperCase()), card);
  site.precios = {[id]: {servicio: 'servicio-de-la-tarifa'}};
  assert.equal((await getPublishedCard(id)).servicio, 'servicio-de-la-tarifa');
  card.visible = false; assert.equal(await getPublishedCard(id), null);
});

test('la sugerencia de servicio se limita a combinaciones de impresión disponibles', () => {
  const options = {disponible:true,combinaciones:[{servicio:id}]};
  assert.equal(links.defaultPrintService(options, id), id);
  assert.equal(links.defaultPrintService(options, 'otro'), '');
  assert.equal(links.defaultPrintService({...options,disponible:false}, id), '');
  assert.equal(links.defaultPrintService(null, id), '');
});

test('la página de cotización conserva sustituciones y valida la ficha otra vez', async () => {
  let reads = 0;
  const published = {codigo:id,nombre:'Volantes',servicio:id};
  const {default:page} = source('src/app/cliente/cotizaciones/nueva/page.tsx',{
    '@/components/client-page-frame': {ClientPageFrame:()=>null},
    '@/components/quote-form': {QuoteForm:()=>null},
    '@/lib/organization-types':organization,
    '@/lib/storefront-card':links,
    '@/lib/published-card':{getPublishedCard:async value=>{reads++; return value===id?published:null;}},
    'next/navigation':{notFound(){throw new Error('404');},redirect(path){throw new Error(path);}},
  });
  const fresh = await page({searchParams:Promise.resolve({ficha:id})});
  assert.match(fresh.props.description,/Volantes/);
  assert.equal(fresh.props.children.props.preferredService,id);
  const previous = await page({searchParams:Promise.resolve({reemplaza:id, pedido:id, solicitud:id, ficha:id})});
  assert.deepEqual(previous.props.children.props.correction,{pedido:id,solicitud:id});
  assert.equal(previous.props.children.props.preferredService,undefined);
  assert.equal(reads,1);
  const removed = await page({searchParams:Promise.resolve({ficha:'22345678-1234-4123-8123-456789abcdef'})});
  assert.match(removed.props.description, /elegir|eligiendo/);
  assert.equal(removed.props.children.props.preferredService, undefined);
  await assert.rejects(page({searchParams:Promise.resolve({ficha:id,archivo:id})}),/404/);
});

test('la portada conserva instalación, sitio genérico, errores y destino de sesión', async () => {
  let setup = {requierePropietario: true};
  let site = {configurada: false, contenido: null, precios: {}};
  let session = {state: 'anonymous'};
  const {default: storefront} = source('src/app/web/page.tsx', {
    '@/lib/identity-server': {getSetupState: async () => setup, getSession: async () => session},
    '@/lib/website-server': {getPublicWebsite: async () => site},
    '@/lib/roles': roles,
    '@/components/website-view': {WebsiteView: () => null},
    'next/navigation': {redirect(path) {throw new Error(path);}},
  });
  await assert.rejects(storefront(), /\/instalacion/);
  setup.requierePropietario = false;
  const empty = (await storefront()).props;
  assert.equal(empty.content, null);
  assert.equal(empty.unavailable, undefined);
  session = {state: 'authenticated', profile: {rol: 'EMPLEADO', debeCambiarContrasena: false}};
  site = {configurada: true, contenido: {nombre: 'Taller'}, precios: {[id]: {importe: '10.00'}}};
  const published = (await storefront()).props;
  assert.equal(published.content.nombre, 'Taller');
  assert.equal(published.precios[id].importe, '10.00');
  assert.equal(published.panel, '/operacion');
  site = null;
  assert.equal((await storefront()).props.unavailable, 'publication');
  setup = null;
  assert.equal((await storefront()).props.unavailable, 'setup');
});

test('el enlace al tutorial recupera su destino tras ingresar y respeta el cambio obligatorio de clave', () => {
  for (const rol of ['CLIENTE','EMPLEADO','ADMIN_ADMIN']) {
    assert.equal(links.accessDestination({rol,debeCambiarContrasena:false},undefined,true),'/tutorial');
    assert.equal(links.accessDestination({rol,debeCambiarContrasena:true},undefined,true),'/cuenta/seguridad');
  }
  assert.equal(links.accessDestination({rol:'CLIENTE',debeCambiarContrasena:false},id,true),'/cliente/cotizaciones/nueva?ficha='+id);
});
