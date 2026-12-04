'use strict';
/**
 * Base de datos central (SQLite integrado en Node ≥ 22.13, sin dependencias).
 * Todas las consultas usan parámetros: nunca se concatena texto del usuario.
 */
const { DatabaseSync } = require('node:sqlite');
const fs = require('node:fs');
const path = require('node:path');

const ESQUEMA = `
PRAGMA foreign_keys = ON;
CREATE TABLE IF NOT EXISTS usuarios (
  id INTEGER PRIMARY KEY,
  correo TEXT NOT NULL UNIQUE COLLATE NOCASE,
  nombre TEXT NOT NULL,
  hash TEXT NOT NULL,
  creado INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS sesiones (
  token TEXT PRIMARY KEY,
  usuario_id INTEGER NOT NULL REFERENCES usuarios(id) ON DELETE CASCADE,
  csrf TEXT NOT NULL,
  expira INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS clientes (
  id INTEGER PRIMARY KEY,
  nombre TEXT NOT NULL,
  nombre_normalizado TEXT NOT NULL UNIQUE,
  creado INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS dispositivos (
  id TEXT PRIMARY KEY,
  fabricante TEXT NOT NULL,
  modelo TEXT NOT NULL,
  version_android TEXT NOT NULL,
  nivel_api INTEGER NOT NULL,
  primera_vez INTEGER NOT NULL,
  ultima_vez INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS revisiones (
  id TEXT PRIMARY KEY,
  folio TEXT NOT NULL UNIQUE COLLATE NOCASE,
  dispositivo_id TEXT NOT NULL REFERENCES dispositivos(id),
  cliente_id INTEGER NOT NULL REFERENCES clientes(id),
  tecnico TEXT NOT NULL,
  fecha INTEGER NOT NULL,
  observaciones_origen TEXT NOT NULL,
  observaciones TEXT NOT NULL,
  version_android TEXT NOT NULL,
  nivel_api INTEGER NOT NULL,
  version_app TEXT NOT NULL,
  recibida INTEGER NOT NULL,
  huella TEXT NOT NULL,
  estado_validacion TEXT NOT NULL,
  advertencias TEXT NOT NULL,
  decision TEXT NOT NULL DEFAULT 'PENDIENTE',
  decision_fecha INTEGER,
  decision_usuario INTEGER REFERENCES usuarios(id),
  decision_nota TEXT,
  carga TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS ix_revisiones_dispositivo ON revisiones(dispositivo_id, fecha);
CREATE INDEX IF NOT EXISTS ix_revisiones_cliente ON revisiones(cliente_id, fecha);
CREATE TABLE IF NOT EXISTS resultados (
  revision_id TEXT NOT NULL REFERENCES revisiones(id) ON DELETE CASCADE,
  orden INTEGER NOT NULL,
  prueba TEXT NOT NULL,
  nombre TEXT NOT NULL,
  resultado TEXT NOT NULL,
  evidencia TEXT NOT NULL,
  recomendacion TEXT NOT NULL,
  PRIMARY KEY (revision_id, prueba)
);
CREATE TABLE IF NOT EXISTS auditoria (
  id INTEGER PRIMARY KEY,
  revision_id TEXT NOT NULL REFERENCES revisiones(id) ON DELETE CASCADE,
  usuario_id INTEGER REFERENCES usuarios(id),
  fecha INTEGER NOT NULL,
  accion TEXT NOT NULL,
  campo TEXT,
  anterior TEXT,
  nuevo TEXT
);
CREATE INDEX IF NOT EXISTS ix_auditoria_revision ON auditoria(revision_id, fecha);
`;

/**
 * Columnas añadidas después de la primera versión. Se agregan con ALTER
 * TABLE para que las bases ya creadas se actualicen sin perder datos.
 */
const COLUMNAS_NUEVAS = [
  ['clientes', 'correo', "TEXT NOT NULL DEFAULT ''"],
  ['clientes', 'telefono', "TEXT NOT NULL DEFAULT ''"],
  ['revisiones', 'cliente_correo', "TEXT NOT NULL DEFAULT ''"],
  ['revisiones', 'cliente_telefono', "TEXT NOT NULL DEFAULT ''"],
  // Fecha y hora en que el teléfono envió la revisión (null en revisiones antiguas)
  ['revisiones', 'enviada', 'INTEGER'],
  ['dispositivos', 'marca', "TEXT NOT NULL DEFAULT ''"],
  // Nombre visible y único: «Google Pixel 8», «Google Pixel 8 (2)»…
  ['dispositivos', 'nombre', "TEXT NOT NULL DEFAULT ''"],
];

/** «Google Pixel 8»: marca (o fabricante) + modelo, sin repetir la marca si el modelo ya la trae. */
function nombreBaseDispositivo({ marca = '', fabricante = '', modelo = '' }) {
  const m = String(marca || fabricante).trim().replace(/\s+/g, ' ');
  const mod = String(modelo).trim().replace(/\s+/g, ' ');
  const marcaBonita = m ? m[0].toUpperCase() + m.slice(1) : '';
  if (!marcaBonita || mod.toLowerCase().startsWith(m.toLowerCase())) return mod || marcaBonita || 'Dispositivo';
  return `${marcaBonita} ${mod}`.trim();
}

/**
 * Varios teléfonos del mismo modelo tienen el mismo nombre de fábrica. Para
 * que no choquen, el primero conserva el nombre y los siguientes reciben un
 * número al final: «Pixel 8», «Pixel 8 (2)», «Pixel 8 (3)»…
 */
function nombreDispositivoLibre(db, base) {
  const usados = db.prepare(`SELECT nombre FROM dispositivos WHERE nombre = ? COLLATE NOCASE
    OR nombre LIKE ? ESCAPE '\\' COLLATE NOCASE`).all(base, `${base.replace(/[\\%_]/g, (c) => `\\${c}`)} (%)`);
  if (!usados.length) return base;
  const exacto = new RegExp(`^${base.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')} \\((\\d+)\\)$`, 'i');
  let mayor = 1;
  for (const { nombre } of usados) {
    const m = exacto.exec(nombre);
    if (m) mayor = Math.max(mayor, Number(m[1]));
  }
  return `${base} (${mayor + 1})`;
}

function migrar(db) {
  for (const [tabla, columna, definicion] of COLUMNAS_NUEVAS) {
    const existe = db.prepare(`PRAGMA table_info(${tabla})`).all().some((c) => c.name === columna);
    if (!existe) db.exec(`ALTER TABLE ${tabla} ADD COLUMN ${columna} ${definicion}`);
  }
  // Dispositivos registrados antes de existir el nombre: se nombran en orden de llegada
  const sinNombre = db.prepare("SELECT id, marca, fabricante, modelo FROM dispositivos WHERE nombre = '' ORDER BY primera_vez, id").all();
  const poner = db.prepare('UPDATE dispositivos SET nombre = ? WHERE id = ?');
  for (const d of sinNombre) poner.run(nombreDispositivoLibre(db, nombreBaseDispositivo(d)), d.id);
  db.exec("CREATE UNIQUE INDEX IF NOT EXISTS ux_dispositivos_nombre ON dispositivos(nombre COLLATE NOCASE) WHERE nombre <> ''");
}

function abrir(ruta) {
  if (ruta !== ':memory:') fs.mkdirSync(path.dirname(path.resolve(ruta)), { recursive: true });
  const db = new DatabaseSync(ruta);
  db.exec('PRAGMA journal_mode = WAL;');
  db.exec(ESQUEMA);
  migrar(db);
  return db;
}

/** Ejecuta fn dentro de una transacción. */
function transaccion(db, fn) {
  db.exec('BEGIN IMMEDIATE');
  try {
    const r = fn();
    db.exec('COMMIT');
    return r;
  } catch (e) {
    db.exec('ROLLBACK');
    throw e;
  }
}

function normalizarNombre(s) {
  return s.normalize('NFD').replace(/[̀-ͯ]/g, '').trim().replace(/\s+/g, ' ').toLowerCase();
}

module.exports = { abrir, transaccion, normalizarNombre, nombreBaseDispositivo, nombreDispositivoLibre };
