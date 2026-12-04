const {test}=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm'),ts=require('typescript');
const transpile=s=>ts.transpileModule(s,{compilerOptions:{module:ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2022}}).outputText;
function proxy(){const calls=[],exports={};vm.runInNewContext(transpile(fs.readFileSync('src/app/api/[...path]/route.ts','utf8')),{exports,require:()=>({uuidPattern:/^[0-9a-f]{8}-[0-9a-f-]{27}$/}),process:{env:{BACKEND_INTERNAL_URL:'http://internal.test'}},Request,Response,Headers,AbortSignal,URL,TextEncoder,TextDecoder,Uint8Array,fetch:async(url,options)=>{calls.push({url,options});return Response.json({ok:true});}});return {api:exports,calls};}
const id='00000000-0000-4000-8000-000000000001';
function invoke(api,path,method='GET',query=''){return api[method](new Request('https://imprenta.test/api/'+path+query,{method,headers:{Cookie:'SESSION=example','X-CSRF-TOKEN':'csrf'},...(method==='POST'?{body:'{"operacion":"same-operation"}'}:{})}),{params:Promise.resolve({path:path.split('/')})});}
test('finanzas conserva período y página hasta el backend y nunca se cachea',async()=>{const {api,calls}=proxy(),r=await invoke(api,'punto/finanzas','GET','?desde=2026-05-02&hasta=2026-11-02&pagina=2');assert.equal(r.status,200);assert.equal(calls[0].url,'http://internal.test/api/punto/finanzas?desde=2026-05-02&hasta=2026-11-02&pagina=2');assert.equal(calls[0].options.cache,'no-store');assert.equal(r.headers.get('cache-control'),'no-store');});
test('movimientos conserva dirección, período amplio y página',async()=>{const {api,calls}=proxy(),r=await invoke(api,'punto/movimientos','GET','?tipo=EGRESOS&periodo=SEMESTRE&pagina=2');assert.equal(r.status,200);assert.equal(calls[0].url,'http://internal.test/api/punto/movimientos?tipo=EGRESOS&periodo=SEMESTRE&pagina=2');assert.equal(calls[0].options.cache,'no-store');});
test('Caja conserva filtros y permite validar con sesión, CSRF y la misma operación',async()=>{
 const base=`operacion/sucursales/${id}/caja`,{api,calls}=proxy();
 const query='?vista=VALIDACIONES&desde=2026-12-01&hasta=2026-12-02&pagina=2';
 assert.equal((await invoke(api,base+'/movimientos','GET',query)).status,200);
 assert.equal(calls[0].url,'http://internal.test/api/'+base+'/movimientos'+query);
 for(const kind of ['RENDICION','TRANSFERENCIA']){
  const route=`${base}/validaciones/${kind}/${id}`;
  assert.equal((await invoke(api,route,'POST')).status,200);
  const call=calls.at(-1);assert.equal(call.options.headers.get('Cookie'),'SESSION=example');assert.equal(call.options.headers.get('X-CSRF-TOKEN'),'csrf');assert.equal(call.options.body,'{"operacion":"same-operation"}');
  assert.equal((await invoke(api,route+'/comprobante')).status,200);
 }
 for(const [path,method] of [[base+'/movimientos','POST'],[base+'/validaciones/REGISTRO/'+id,'POST'],[base+'/validaciones/OTRO/'+id,'POST'],[base+'/validaciones/RENDICION/no-es-uuid','POST'],[base+'/validaciones/RENDICION/'+id+'/comprobante','POST']]){
  const p=proxy();assert.notEqual((await invoke(p.api,path,method)).status,200);assert.equal(p.calls.length,0);
 }
});
test('recepción, cobro y entrega conservan sesión, CSRF y operación',async()=>{for(const path of ['punto/recibir',`punto/pedidos/${id}/entregar`,`punto/pedidos/${id}/efectivo-entrega`,`punto/pedidos/${id}/cobrar`,`punto/pedidos/${id}/cobro-entrega`,`admin/puntos-entrega/cuentas/${id}`,`operacion/pedidos/${id}/entrega/cobrar-efectivo`]){const {api,calls}=proxy();assert.equal((await invoke(api,path,'POST')).status,200,path);assert.equal(calls[0].options.headers.get('Cookie'),'SESSION=example');assert.equal(calls[0].options.headers.get('X-CSRF-TOKEN'),'csrf');assert.equal(calls[0].options.body,'{"operacion":"same-operation"}');}});
test('no se amplían métodos ni rutas del mostrador',async()=>{for(const [path,method,status] of [['punto/contexto','POST',405],['punto/pedidos/'+id+'/eliminar','POST',404],['punto/pedidos/no-es-uuid','GET',404],['punto/finanzas','POST',405]]){const {api,calls}=proxy();assert.equal((await invoke(api,path,method)).status,status);assert.equal(calls.length,0);}});
test('la presentación del lote conserva sesión y sólo admite POST en un recorrido válido',async()=>{
  const {api,calls}=proxy();
  const path=`rider/recorridos/${id}/presentar`;
  assert.equal((await invoke(api,path,'GET')).status,405);
  assert.equal((await invoke(api,'rider/recorridos/no-es-uuid/presentar','POST')).status,404);
  assert.equal((await invoke(api,path,'POST')).status,200);
  assert.equal(calls.length,1);
  assert.equal(calls[0].url,'http://internal.test/api/'+path);
  assert.equal(calls[0].options.headers.get('Cookie'),'SESSION=example');
  assert.equal(calls[0].options.headers.get('X-CSRF-TOKEN'),'csrf');
});
test('la cuenta del punto entra a su bandeja y primero cambia la contraseña inicial',()=>{const exports={};vm.runInNewContext(transpile(fs.readFileSync('src/lib/roles.ts','utf8')),{exports});assert.equal(exports.sessionHome({rol:'EMPLEADO',puntoRetiro:true,debeCambiarContrasena:false}),'/punto-retiro');assert.equal(exports.sessionHome({rol:'EMPLEADO',puntoRetiro:true,debeCambiarContrasena:true}),'/cuenta/seguridad');assert.equal(exports.sessionHome({rol:'EMPLEADO',puntoRetiro:false,debeCambiarContrasena:false}),'/operacion');});

test('retiros permite consultar y registrar el cobro conservando la sucursal y la operación',async()=>{
 const path=`operacion/sucursales/${id}/retiros/${id}/pagos`;
 const {api,calls}=proxy();
 assert.equal((await invoke(api,path)).status,200);
 assert.equal(calls[0].url,'http://internal.test/api/'+path);
 assert.equal((await invoke(api,path+'/recibir','POST')).status,200);
 assert.equal(calls[1].options.headers.get('Cookie'),'SESSION=example');
 assert.equal(calls[1].options.headers.get('X-CSRF-TOKEN'),'csrf');
 assert.equal(calls[1].options.body,'{"operacion":"same-operation"}');
 for(const [route,method] of [[path,'POST'],[path+'/recibir','GET'],[path+'/devolver','POST']]){
  const {api,calls}=proxy();assert.notEqual((await invoke(api,route,method)).status,200);assert.equal(calls.length,0);
 }
});

test('el móvil consulta disponibilidad y conserva el filtro de jornada', async () => {
  const {api,calls}=proxy();
  for (const [route,method] of [['admin/sucursales/disponibilidad','GET'],['admin/sucursales/disponibilidad/'+id,'PUT']]) {
    assert.equal((await invoke(api,route,method)).status,200);
    assert.equal(calls.at(-1).options.method,method);
  }
  await invoke(api,'rider/recorridos','GET','?jornada=true');
  assert.equal(calls.at(-1).url,'http://internal.test/api/rider/recorridos?jornada=true');
  assert.equal((await invoke(api,'admin/sucursales/disponibilidad/no-es-uuid','PUT')).status,404);
  assert.equal((await invoke(api,'admin/sucursales/disponibilidad/'+id,'POST')).status,405);
});

test('el mostrador admite un PDF de 2 MiB en base64 y limita sólo las entregas con adjunto', async () => {
  const {api,calls}=proxy(), root='punto/pedidos/'+id+'/';
  const pdf=JSON.stringify({comprobante:Buffer.alloc(2*1024*1024).toString('base64')});
  async function send(action,body) {
    const path=root+action;
    const request=new Request('https://imprenta.test/api/'+path,{method:'POST',headers:{
      'Content-Type':'application/json','Cookie':'SESSION=example','X-CSRF-TOKEN':'csrf'
    },body});
    return api.POST(request,{params:Promise.resolve({path:path.split('/')})});
  }
  for(const action of ['transferencia-entrega','comprobante-entrega']) {
    assert.equal((await send(action,pdf)).status,200);
    const {options}=calls.at(-1);
    assert.equal(options.body,pdf);
    assert.equal(options.headers.get('X-CSRF-TOKEN'),'csrf');
    assert.equal(options.headers.get('Cookie'),'SESSION=example');
    assert.equal((await send(action,pdf+' '.repeat(20000))).status,413);
    assert.equal((await invoke(api,root+action,'GET')).status,405);
  }
  for(const action of ['validar-codigo','entrega-con-aviso']) {
    assert.equal((await send(action,'{}')).status,200);
    assert.equal((await send(action,pdf)).status,413);
  }
  assert.equal(calls.length,4);
});
