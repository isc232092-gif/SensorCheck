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

module.exports = {
  PRUEBAS, RESULTADOS, RANGO, DECISIONES, ESTADOS_VALIDACION,
  FOLIO, UUID, MAX_TEXTO_CORTO, MAX_OBSERVACIONES,
};
