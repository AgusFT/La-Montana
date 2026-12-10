const {test}=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),ts=require('typescript');
require.extensions['.ts']=(m,p)=>m._compile(ts.transpileModule(fs.readFileSync(p,'utf8'),{compilerOptions:{module:ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2022}}).outputText,p);
const {localDestination,productionPrinter,canStartProduction,productionStartRequest}=require('../src/lib/local-print.ts');
const equipment=(codigoPublico,compatible=true,recomendada=false)=>({codigoPublico,compatible,recomendada});
const printers=[equipment('catalog-only',true,true),equipment('hp1102'),equipment('disabled'),equipment('incompatible',false)];
const panel={disponible:true,conexiones:[{impresora:'hp1102',cola:'HP LaserJet P1102w',habilitada:true},{impresora:'disabled',cola:'Disabled',habilitada:false},{impresora:'incompatible',cola:'Other',habilitada:true}]};
test('la preparación elige una cola vinculada y nunca recomienda un equipo sólo manual para el envío',()=>{
 assert.equal(productionPrinter(printers,panel,'LOCAL','catalog-only'),'hp1102');
 assert.equal(localDestination(panel,printers[1]).cola,'HP LaserJet P1102w');
 for(const p of [printers[0],printers[2],printers[3]])assert.equal(localDestination(panel,p),undefined);
 assert.equal(productionPrinter(printers,{...panel,disponible:false},'LOCAL','hp1102'),'');
 assert.equal(productionPrinter(printers,null,'LOCAL','MANUAL'),'');
});
test('no se puede despachar sin confirmación ni cola válida',()=>{
 assert.equal(canStartProduction(printers,panel,'LOCAL','hp1102',false),false);
 assert.equal(canStartProduction(printers,panel,'LOCAL','hp1102',true),true);
 for(const id of ['','catalog-only','disabled','incompatible','MANUAL'])assert.equal(canStartProduction(printers,panel,'LOCAL',id,true),false);
 assert.equal(canStartProduction(printers,null,'LOCAL','hp1102',true),false);
});
test('el registro externo ignora el catálogo y admite un motivo opcional',()=>{
 for(const previous of ['hp1102','catalog-only','']){
  assert.equal(productionPrinter(printers,panel,'MANUAL',previous),'');
  assert.equal(canStartProduction(printers,panel,'MANUAL',previous,true,'  '),true);
  assert.equal(canStartProduction(printers,panel,'MANUAL',previous,false,'Equipo prestado'),true);
 }
 assert.equal(canStartProduction([],null,'MANUAL','',false),true);
 assert.equal(canStartProduction([],null,'MANUAL','',false,'Falla en el taller'),true);
 assert.equal(canStartProduction([],null,'MANUAL','',false,'a'.repeat(501)),false);
 assert.equal(productionPrinter(printers,panel,'LOCAL',''),'hp1102');
});
test('el modo local utiliza el envío real con el ítem y la impresora elegidos; manual nunca encola',()=>{
 const base='/api/operacion/pedidos/pedido/produccion';
 const local=productionStartRequest(base,'LOCAL',8,'pdf-1','hp1102','', 'op-1');
 assert.equal(local.path,base+'/enviar-local');
 assert.deepEqual(JSON.parse(local.body),{operacion:'op-1',version:8,item:'pdf-1',impresora:'hp1102',motivo:'',confirmacionEnvio:true});
 const manual=productionStartRequest(base,'MANUAL',8,'pdf-2','hp1102','Fuera del sistema','op-2');
 assert.equal(manual.path,base+'/registrar-manual');
 assert.deepEqual(JSON.parse(manual.body),{operacion:'op-2',version:8,item:'pdf-2',impresora:null,motivo:'Fuera del sistema',confirmacionManual:true});
 assert.equal(JSON.parse(productionStartRequest(base,'MANUAL',8,'pdf-2','','Otro recurso','op-3').body).impresora,null);
});
