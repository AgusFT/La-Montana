const {test}=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),ts=require('typescript');
require.extensions['.ts']=(m,p)=>m._compile(ts.transpileModule(fs.readFileSync(p,'utf8'),{compilerOptions:{module:ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2022}}).outputText,p);
const {durationMinutes,durationInput,validArchivePolicy,policyLines,quoteDurationMinutes,quoteDurationMax}=require('../src/lib/payment-archive-policy.ts');
test('minutos, horas y días se normalizan sin aproximaciones',()=>{assert.equal(durationMinutes('15','MINUTOS'),15);assert.equal(durationMinutes('6','HORAS'),360);assert.equal(durationMinutes('1','DIAS'),1440);assert.equal(durationMinutes('30','DIAS'),43200);});
test('plazos vacíos, fraccionarios o superiores a treinta días se rechazan',()=>{for(const value of ['','0','-1','1.5','1e3','43201'])assert.throws(()=>durationMinutes(value,'MINUTOS'));assert.throws(()=>durationMinutes('31','DIAS'));});
test('se recupera la unidad apropiada sin inventar plazo legado',()=>{assert.deepEqual(durationInput(undefined),{value:'',unit:'MINUTOS'});assert.deepEqual(durationInput(90),{value:'90',unit:'MINUTOS'});assert.deepEqual(durationInput(120),{value:'2',unit:'HORAS'});assert.deepEqual(durationInput(1440),{value:'1',unit:'DIAS'});});
test('conservación sólo permite 24, 48 y 72, con aviso anterior al vencimiento',()=>{for(const h of [24,48,72])assert(validArchivePolicy({plazoMinutos:60,recordatorioMinutos:15,retencionHoras:h}));for(const h of [0,25,96,'72'])assert(!validArchivePolicy({plazoMinutos:60,recordatorioMinutos:15,retencionHoras:h}));for(const n of [0,60,61,-1,1.5])assert(!validArchivePolicy({plazoMinutos:60,recordatorioMinutos:n,retencionHoras:72}));assert(validArchivePolicy({plazoMinutos:1,recordatorioMinutos:null,retencionHoras:72}));});
test('resumen separa vencimiento, conservación y verificación obligatoria',()=>{const lines=policyLines({plazoMinutos:60,recordatorioMinutos:15,retencionHoras:72}).join(' ');assert.match(lines,/después del vencimiento: 72 h · Recomendada/);assert.match(lines,/suspende siempre/);assert.match(lines,/resolución administrativa/);assert.match(policyLines(null)[0],/Falta definir/);});

test('la vigencia de la cotización conserva el rango de minutos del servidor',()=>{
 for(const [unit,factor] of Object.entries({MINUTOS:1,HORAS:60,DIAS:1440})){
  const max=quoteDurationMax(unit);
  assert.equal(quoteDurationMinutes(String(max),unit),max*factor);
  for(const value of [String(max+1),'0','1.5','-1','1e2',''])assert.throws(()=>quoteDurationMinutes(value,unit));
 }
 assert.equal(quoteDurationMinutes('45','DIAS'),64800);
 for(const minutes of [1,73,3600,43200,2147483647]){
  const {value,unit}=durationInput(minutes);assert.equal(quoteDurationMinutes(value,unit),minutes);
 }
});
