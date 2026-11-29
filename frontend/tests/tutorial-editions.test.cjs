const {test} = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const ts = require("typescript");
require.extensions[".ts"] = (module, file) => {
  const source = fs.readFileSync(file, "utf8");
  module._compile(ts.transpileModule(source, {compilerOptions:{module:ts.ModuleKind.CommonJS, target:ts.ScriptTarget.ES2022}}).outputText, file);
};
const {isPracticeState, lessons, chapterExample} = require("../src/lib/tutorial-practice.ts");

test("el avance histórico se interpreta con sus títulos originales y la guía nueva parte de cero", () => {
  const anterior = {estado:"PAUSADO", intento:1, total:8, completados:["Interpretar el tablero"]};
  const current = {version:2, anterior, recorrido:"propietario", permisos:[], estado:"NUEVO",
    intento:0, revision:0, paso:lessons.propietario[0][0], completados:[], elecciones:{}};
  assert.equal(isPracticeState(current), true);
  assert.equal(isPracticeState({...current, anterior:null}), true);
  assert.equal(isPracticeState({...current, version:1}), false);
  assert.equal(isPracticeState({...current, anterior:{...anterior, total:0}}), false);
  assert.equal(isPracticeState({...current, paso:"capitulo-inexistente"}), false);
});

test("consultar capítulos de los tres roles admite ejemplos independientes en cualquier orden", () => {
  for (const [role, chapters] of Object.entries(lessons)) {
    assert.equal(new Set(chapters.map(([id])=>id)).size, chapters.length);
    for (const [id] of chapters) {
      const initial = chapterExample(role,id);
      const edited = chapterExample(role,id);
      edited.cambioDeConsulta = "local";
      assert.equal(initial.cambioDeConsulta, undefined);
      assert.equal(chapterExample(role,id).cambioDeConsulta, undefined);
    }
  }
});
