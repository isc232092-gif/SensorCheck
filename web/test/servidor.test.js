'use strict';
/**
 * Pruebas de extremo a extremo: Android (simulado con el contrato real)
 * → API → base de datos → plataforma web → PDF.
 */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { crearApp } = require('../src/app');
const { validarRevision } = require('../src/validacion');

const CLAVE = 'clave-dispositivo-de-pruebas-123';
const BASE = JSON.parse(fs.readFileSync(path.join(__dirname, 'fixtures', 'revision-android.json'), 'utf8'));
const copia = (cambios = {}) => ({ ...structuredClone(BASE), ...cambios });

let app;
let url;
let cookie;
let csrf;

before(async () => {
  app = crearApp({ db: ':memory:', clavesDispositivo: [CLAVE] });
  app.auth.crearUsuario('admin@ejemplo.com', 'Administración', 'contraseña-segura-1');
  await new Promise((r) => app.servidor.listen(0, '127.0.0.1', r));
  url = `http://127.0.0.1:${app.servidor.address().port}`;
});
after(() => app.servidor.close());

const enviarRevision = (carga, clave = CLAVE, id = carga.id) => fetch(`${url}/api/v1/revisiones/${id}`, {
  method: 'PUT',
  headers: { 'Content-Type': 'application/json; charset=utf-8', 'X-Clave-Dispositivo': clave },
  body: JSON.stringify(carga),
});
const web = (ruta, opciones = {}) => fetch(`${url}${ruta}`, { redirect: 'manual', ...opciones, headers: { Cookie: cookie ?? '', ...(opciones.headers ?? {}) } });
const formulario = (ruta, datos) => web(ruta, {
  method: 'POST',
  headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
  body: new URLSearchParams(datos).toString(),
});

test('salud', async () => {
  const r = await fetch(`${url}/api/v1/salud`);
  assert.equal(r.status, 200);
});

test('RF-13: sin clave de dispositivo se rechaza', async () => {
  assert.equal((await enviarRevision(copia(), 'incorrecta')).status, 401);
});

test('RF-13: datos no válidos → 422 con la lista de errores', async () => {
  const mala = copia({ folio: 'x', cliente: '', pruebas: [{ prueba: 'INVENTADA', resultado: 'BIEN', nombre: 'X', evidencia: [] }] });
  const r = await enviarRevision(mala);
  assert.equal(r.status, 422);
  const cuerpo = await r.json();
  assert.ok(cuerpo.errores.some((e) => e.startsWith('folio')));
  assert.ok(cuerpo.errores.some((e) => e.startsWith('cliente')));
  assert.ok(cuerpo.errores.some((e) => e.includes('desconocida')));
  assert.ok(cuerpo.errores.some((e) => e.includes('resultado')));
});

test('RF-13: id de la ruta distinto al del cuerpo', async () => {
  const r = await enviarRevision(copia(), CLAVE, '00000000-0000-4000-8000-000000000000');
  assert.equal(r.status, 422);
});

test('RF-12/RF-14: registrar y reenviar no duplica (idempotente)', async () => {
  const r1 = await enviarRevision(copia());
  assert.equal(r1.status, 201);
  const r2 = await enviarRevision(copia());
  assert.equal(r2.status, 200);
  assert.equal((await r2.json()).estado, 'existente');
  assert.equal(app.db.prepare('SELECT COUNT(*) n FROM revisiones').get().n, 1);
  assert.equal(app.db.prepare('SELECT COUNT(*) n FROM resultados').get().n, 2);
});

test('conflictos: mismo id con otro contenido o folio repetido → 409', async () => {
  assert.equal((await enviarRevision(copia({ cliente: 'Otro' }))).status, 409);
  const otroId = copia({ id: '11111111-2222-4333-8444-555555555555' });
  assert.equal((await enviarRevision(otroId)).status, 409);
});

test('validación: multitáctil aprobado sin evidencia de 5 contactos genera advertencia', () => {
  const c = copia();
  c.pruebas[0].evidencia = ['Máximo de contactos simultáneos detectados: 2'];
  const { errores, advertencias } = validarRevision(c, c.id);
  assert.deepEqual(errores, []);
  assert.ok(advertencias.some((a) => a.includes('Multitáctil')));
});

test('RF-22: la web exige iniciar sesión', async () => {
  const r = await web('/');
  assert.equal(r.status, 303);
  assert.equal(r.headers.get('location'), '/login');
});

test('RF-22: contraseña incorrecta y correcta', async () => {
  const mal = await formulario('/login', { correo: 'admin@ejemplo.com', clave: 'no-es' });
  assert.equal(mal.status, 401);
  const bien = await formulario('/login', { correo: 'ADMIN@ejemplo.com', clave: 'contraseña-segura-1' });
  assert.equal(bien.status, 303);
  const set = bien.headers.get('set-cookie');
  assert.match(set, /HttpOnly/);
  assert.match(set, /SameSite=Lax/);
  cookie = set.split(';')[0];
  const html = await (await web('/')).text();
  csrf = /name="csrf" value="([^"]+)"/.exec(html)[1];
  assert.match(html, /SC-20261127-101500-3DEF/);
});

test('RF-16: el detalle muestra exactamente las pruebas almacenadas', async () => {
  const html = await (await web(`/revisiones/${BASE.id}`)).text();
  assert.match(html, /Multitáctil/);
  assert.match(html, /Máximo de contactos simultáneos detectados: 5/);
  assert.match(html, /Inconclusa/); // GPS INDETERMINADO
  assert.match(html, /2 pruebas realizadas/);
  // Pruebas que no vinieron en la revisión no aparecen
  assert.doesNotMatch(html, /Giroscopio|Acelerómetro|Bluetooth/);
  assert.match(html, /Cliente Demostración/);
  assert.match(html, /Técnico Uno/);
  assert.match(html, /abc123def/);
});

test('búsqueda de clientes (sin acentos) y dispositivos', async () => {
  const h1 = await (await web('/buscar?q=demostracion')).text();
  assert.match(h1, /Clientes \(1\)/);
  const h2 = await (await web('/buscar?q=pixel')).text();
  assert.match(h2, /Dispositivos \(1\)/);
});

test('edición de observaciones exige CSRF y queda en la trazabilidad', async () => {
  const sin = await formulario(`/revisiones/${BASE.id}/observaciones`, { observaciones: 'x' });
  assert.equal(sin.status, 403);
  const con = await formulario(`/revisiones/${BASE.id}/observaciones`, { csrf, observaciones: 'Cambio de cristal recomendado' });
  assert.equal(con.status, 303);
  const fila = app.db.prepare("SELECT * FROM auditoria WHERE campo = 'observaciones'").get();
  assert.equal(fila.anterior, 'Pantalla con rayón leve');
  assert.equal(fila.nuevo, 'Cambio de cristal recomendado');
  assert.ok(fila.usuario_id);
  const html = await (await web(`/revisiones/${BASE.id}`)).text();
  assert.match(html, /Originales del técnico: Pantalla con rayón leve/);
});

test('aceptación o rechazo del cliente', async () => {
  const r = await formulario(`/revisiones/${BASE.id}/decision`, { csrf, decision: 'ACEPTADA', nota: 'Firmó conforme' });
  assert.equal(r.status, 303);
  const fila = app.db.prepare('SELECT decision, decision_nota FROM revisiones WHERE id = ?').get(BASE.id);
  assert.deepEqual({ ...fila }, { decision: 'ACEPTADA', decision_nota: 'Firmó conforme' });
  assert.equal((await formulario(`/revisiones/${BASE.id}/decision`, { csrf, decision: 'INVENTADA' })).status, 400);
  const registros = await (await web('/registros?decision=ACEPTADA')).text();
  assert.match(registros, /1 revisiones/);
});

test('comparar dos revisiones del mismo dispositivo', async () => {
  const segunda = copia({ id: 'aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee', folio: 'SC-SEGUNDA', fecha: BASE.fecha + 3600_000 });
  segunda.pruebas = [{ ...BASE.pruebas[1], resultado: 'CORRECTO', evidencia: ['Posición GPS obtenida'] }];
  assert.equal((await enviarRevision(segunda)).status, 201);
  const html = await (await web(`/comparar?sel=${BASE.id}&sel=${segunda.id}`)).text();
  assert.match(html, /Mejoró/); // GPS: Inconclusa → Correcto
  assert.match(html, /No incluida/); // multitáctil no se ejecutó en la segunda
  const hist = await (await web('/dispositivos/abc123def')).text();
  assert.match(hist, /SC-SEGUNDA/);
});

test('no se comparan revisiones de dispositivos distintos', async () => {
  const otra = copia({ id: 'bbbbbbbb-bbbb-4ccc-8ddd-eeeeeeeeeeee', folio: 'SC-OTRO-EQUIPO' });
  otra.dispositivo = { ...otra.dispositivo, id: 'otro-equipo' };
  assert.equal((await enviarRevision(otra)).status, 201);
  assert.equal((await web(`/comparar?sel=${BASE.id}&sel=${otra.id}`)).status, 400);
});

test('RF-20: reporte PDF válido con la revisión', async () => {
  const r = await web(`/revisiones/${BASE.id}/pdf`);
  assert.equal(r.status, 200);
  assert.equal(r.headers.get('content-type'), 'application/pdf');
  const pdf = Buffer.from(await r.arrayBuffer());
  const texto = pdf.toString('latin1');
  assert.ok(texto.startsWith('%PDF-1.4'));
  assert.ok(texto.trimEnd().endsWith('%%EOF'));
  // Tabla xref coherente: cada desplazamiento apunta al inicio de su objeto
  const inicioXref = Number(/startxref\n(\d+)/.exec(texto)[1]);
  assert.ok(texto.slice(inicioXref).startsWith('xref'));
  const entradas = [...texto.slice(inicioXref).matchAll(/^(\d{10}) 00000 n $/gm)].map((m) => Number(m[1]));
  entradas.forEach((d, i) => assert.ok(texto.slice(d).startsWith(`${i + 1} 0 obj`), `objeto ${i + 1}`));
  assert.ok(texto.includes('SC-20261127-101500-3DEF'));
  assert.ok(texto.includes('Multit\xE1ctil')); // acento en WinAnsi
  assert.ok(texto.includes('Aceptada por el cliente'));
});

test('el HTML escapa los datos recibidos', async () => {
  const x = copia({ id: 'cccccccc-bbbb-4ccc-8ddd-eeeeeeeeeeee', folio: 'SC-XSS', cliente: '<script>alert(1)</script>' });
  assert.equal((await enviarRevision(x)).status, 201);
  const html = await (await web(`/revisiones/${x.id}`)).text();
  assert.doesNotMatch(html, /<script>alert/);
  assert.match(html, /&lt;script&gt;/);
});

test('cerrar sesión invalida la cookie', async () => {
  const r = await formulario('/salir', { csrf });
  assert.equal(r.status, 303);
  assert.equal((await web('/')).status, 303);
});
