const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const ts = require('typescript');
require.extensions['.ts'] = (module, path) => module._compile(ts.transpileModule(fs.readFileSync(path, 'utf8'), {
  compilerOptions: {module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022},
}).outputText, path);
const {normalizedWhatsapp, isSiteOptions, isSiteContent, isSiteState, isSitePublic, differingSiteFields} = require('../src/lib/website-types.ts');

const key = '12345678-1234-4123-8123-456789abcdef';
const card = {codigo:key, tipo:'PRODUCTO', nombre:'Folletos', descripcion:'A5', servicio:null, imagenes:[], orden:0, visible:true};
const content = {nombre:'Imprenta', titulo:'Impresión', descripcion:'', logo:null, logoAlt:'', portada:null, portadaAlt:'', correo:'', telefono:'', direccion:'', secciones:['PORTADA','CATALOGO'], fichas:[card]};
const price = {servicio:key, importe:'90.00', moneda:'ARS', unidad:'carilla', variante:'A4 B/N'};

test('una publicación histórica sin referencia ni WhatsApp sigue siendo legible', () => {
  assert.ok(isSiteContent(content));
  assert.ok(isSitePublic({configurada:true, version:1, publicadaEn:'2026-11-01', contenido:content}));
  assert.ok(isSiteContent({...content, fichas:[{...card, referenciaPrecio:'T:variante', cantidadReferencia:100}]}));
  for(const quantity of [0,1.2,10001,'1']) {
    assert.equal(isSiteContent({...content, fichas:[{...card, referenciaPrecio:'T:variante', cantidadReferencia:quantity}]}),false);
  }
});

test('el editor requiere permisos explícitos y un mapa de precios por ficha', () => {
  const state = {borrador:{version:1, contenido:content, carpeta:'', actualizadaEn:'2026-11-29'}, publicada:null, precios:{[key]:price}, permisos:{publicar:false,carpeta:false}};
  assert.ok(isSiteState(state));
  assert.equal(isSiteState({...state,permisos:undefined}),false);
  assert.equal(isSiteState({...state,permisos:{publicar:'false',carpeta:false}}),false);
  assert.equal(isSiteState({...state,precios:{[key]:{...price,moneda:'USD'}}}),false);
});

test('el selector acepta las tarifas calculadas y un catálogo sin variantes vigentes', () => {
  assert.ok(isSiteOptions({servicios:[], tarifas:[]}));
  const services = [{codigoPublico:key,nombre:'Imprimir',tipo:'IMPRESION'}];
  assert.ok(isSiteOptions({servicios:services,tarifas:[{...price,referencia:'I:variante'}]}));
  assert.equal(isSiteOptions({servicios:services,tarifas:[{...price,referencia:''}]}),false);
});

test('el número de WhatsApp se normaliza para publicación y permite retirar el botón', () => {
  assert.equal(normalizedWhatsapp('+54 (9) 221-555.0123'),'5492215550123');
  assert.equal(normalizedWhatsapp(''), '');
  for(const invalid of ['--', '5412', '0054 9 221 555 0123', '+1234567890123456', 'https://ejemplo.test', '54 ext 12']) {
    assert.equal(normalizedWhatsapp(invalid),null);
  }
});

test('el conflicto identifica fotos, referencias y contacto sin confundir los campos históricos vacíos', () => {
  assert.deepEqual(differingSiteFields(content,{...content,whatsapp:null,fichas:[{...card,referenciaPrecio:'',cantidadReferencia:1}]}),[]);
  assert.deepEqual(differingSiteFields({...content,whatsapp:'5492215550123',fichas:[{...card,imagenes:[{codigo:key,alternativo:'Ejemplo'}]}]},content),['WhatsApp','Ficha «Folletos»']);
  assert.deepEqual(differingSiteFields(content,{...content,fichas:[{...card,referenciaPrecio:'I:otra'}]}),['Ficha «Folletos»']);
});
