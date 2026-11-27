'use strict';
const { test } = require('node:test');
const assert = require('node:assert/strict');
const { DocumentoPdf, aWinAnsi } = require('../src/pdf');

test('WinAnsi conserva acentos y sustituye lo no representable', () => {
  assert.equal(aWinAnsi('áéíóú ñ ¿¡ °'), 'áéíóú ñ ¿¡ °');
  assert.equal(aWinAnsi('…—•').split('').map((c) => c.charCodeAt(0)).join(','), '133,151,149');
  assert.equal(aWinAnsi('漢'), '?');
});

test('texto largo se reparte en varias páginas', () => {
  const doc = new DocumentoPdf({ titulo: 'Prueba' });
  for (let i = 0; i < 200; i++) doc.texto(`Línea ${i} con contenido suficiente para ocupar espacio en la página`);
  doc.fila(['Celda', 'x '.repeat(3000)], [0.3, 0.7]);
  const pdf = doc.finalizar().toString('latin1');
  const paginas = Number(/\/Count (\d+)/.exec(pdf)[1]);
  assert.ok(paginas >= 4, `páginas: ${paginas}`);
  assert.ok(pdf.includes(`página ${paginas} de ${paginas}`));
});
