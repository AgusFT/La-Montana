const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs'),ts=require('typescript');
require.extensions['.ts']=(module,file)=>module._compile(ts.transpileModule(fs.readFileSync(file,'utf8'),{compilerOptions:{module:ts.ModuleKind.CommonJS}}).outputText,file);
const {isPreparation,nextStep,continuationHref,installationAllowed,configurationPhaseAllowed}=require('../src/lib/installation-types.ts');
const codes=['propietario','correo','sucursal','papeles','servicios','precios','modelo','pagos','recursos','entrega','activacion'];
function preparation(done){return {activa:false,numero:null,origen:'SIN_CONFIGURACION',borradorPendiente:null,pasos:[],guia:{primeraInstalacion:true,faseDisponible:1,versionBorrador:null,pendientesFase:[],etapas:codes.map((codigo,i)=>({codigo,titulo:codigo,detalle:'Qué guardar y dónde',completa:i<done,habilitada:i<=done,enlace:i===3?'/administracion/catalogo?bloque=papeles#catalogo-base':i===4?'/administracion/catalogo?bloque=servicios#catalogo-base':i===7?'/administracion/configuracion?fase=3#configuracion-operativa':'/administracion/configuracion'}))}};}
test('la continuación usa el primer requisito real y conserva sus destinos específicos',()=>{
 for(let done=1;done<11;done++) {const data=preparation(done);assert.equal(isPreparation(data),true);assert.equal(nextStep(data).codigo,codes[done]);assert.equal(continuationHref(data),data.guia.etapas[done].enlace);}
 const partial=preparation(9);partial.guia.etapas[3].completa=false;assert.match(continuationHref(partial),/bloque=papeles/);assert.equal(partial.guia.etapas[8].completa,true);
 const active={...partial,activa:true,guia:{...partial.guia,primeraInstalacion:false}};assert.equal(continuationHref(active),'/administracion');
});
test('datos desconocidos o incompletos no habilitan pasos protegidos',()=>{
 const data=preparation(1);assert.equal(installationAllowed(data,'catalogo'),false);assert.equal(installationAllowed(null,'configuracion'),false);
 assert.equal(isPreparation({...data,guia:{...data.guia,etapas:data.guia.etapas.slice(1)}}),false);
 data.guia.etapas[1].enlace='https://fuera.example/';assert.equal(isPreparation(data),false);
});

test('un requisito anterior pendiente no impide revisar fases guardadas válidas',()=>{
 const data=preparation(9);data.guia.faseDisponible=3;data.guia.etapas[7].completa=false;
 assert.equal(configurationPhaseAllowed(data,3),true);assert.equal(configurationPhaseAllowed(data,4),true);assert.equal(configurationPhaseAllowed(data,6),false);
 data.guia.etapas[8].completa=false;assert.equal(configurationPhaseAllowed(data,4),false);
});
