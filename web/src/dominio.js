'use strict';
/**
 * Reglas compartidas con la app Android (domain/diagnostico y domain/revision).
 * Si cambia el catálogo de pruebas en la app, debe actualizarse aquí.
 */

const PRUEBAS = [
  'TACTIL', 'MULTITACTIL', 'COLORES', 'PIXELES',
  'ACELEROMETRO', 'GIROSCOPIO', 'PROXIMIDAD', 'LUZ', 'MAGNETOMETRO',
  'CAMARA_TRASERA', 'CAMARA_FRONTAL', 'FLASH',
  'ALTAVOZ', 'MICROFONO',
  'VIBRACION',
  'WIFI', 'BLUETOOTH', 'GPS',
  'BATERIA', 'ALMACENAMIENTO', 'RAM', 'BOTONES',
  'HUELLA', 'ROSTRO',
];

/** Mismas etiquetas que ResultadoPrueba en la app. */
const RESULTADOS = {
  CORRECTO: 'Correcto',
  FALLO: 'Falló',
  INDETERMINADO: 'Inconclusa',
  SIN_RESPUESTA: 'Sin respuesta',
  NO_COMPATIBLE: 'No compatible',
  NO_EJECUTADO: 'No ejecutado',
};

/** Orden para comparar revisiones; null = no comparable (no se evaluó el componente). */
const RANGO = { CORRECTO: 3, INDETERMINADO: 2, SIN_RESPUESTA: 1, FALLO: 0, NO_COMPATIBLE: null, NO_EJECUTADO: null };

const DECISIONES = {
  PENDIENTE: 'Pendiente de respuesta',
  ACEPTADA: 'Aceptada por el cliente',
  RECHAZADA: 'Rechazada por el cliente',
};

const ESTADOS_VALIDACION = {
  VALIDADA: 'Validada',
  CON_ADVERTENCIAS: 'Validada con advertencias',
};

const FOLIO = /^[A-Za-z0-9][A-Za-z0-9_-]{2,39}$/;
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const MAX_TEXTO_CORTO = 120;
const MAX_OBSERVACIONES = 2000;
/**
 * Reglas mínimas del servidor. La app es más estricta (nombre ≤ 50 letras, teléfono de
 * 10 dígitos, correo con dominio válido); aquí se aceptan también revisiones anteriores.
 */
const CORREO = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;
const MAX_CORREO = 120;
const TELEFONO = /^\+?[0-9 ()-]+$/;

function telefonoValido(t) {
  const digitos = (t.match(/[0-9]/g) ?? []).length;
  return t.length <= 25 && TELEFONO.test(t) && digitos >= 7 && digitos <= 15;
}

/** Orden de los grupos de la ficha técnica (domain/dispositivo/FichaTecnica.kt). */
const GRUPOS_FICHA = [
  'Identificación', 'Sistema', 'Procesador', 'Memoria y almacenamiento',
  'Pantalla', 'Batería', 'Cámaras y sensores', 'Conectividad',
];

/** Agrupa la ficha en el orden de GRUPOS_FICHA; los grupos desconocidos van al final. */
function agruparFicha(ficha = []) {
  const grupos = new Map();
  ficha.forEach((f) => {
    if (!grupos.has(f.grupo)) grupos.set(f.grupo, []);
    grupos.get(f.grupo).push(f);
  });
  const orden = [...GRUPOS_FICHA, ...[...grupos.keys()].filter((g) => !GRUPOS_FICHA.includes(g))];
  return orden.filter((g) => grupos.has(g)).map((g) => [g, grupos.get(g)]);
}

module.exports = {
  PRUEBAS, RESULTADOS, RANGO, DECISIONES, ESTADOS_VALIDACION,
  FOLIO, UUID, MAX_TEXTO_CORTO, MAX_OBSERVACIONES,
  CORREO, MAX_CORREO, telefonoValido, GRUPOS_FICHA, agruparFicha,
};
