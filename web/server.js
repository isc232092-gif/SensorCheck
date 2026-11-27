'use strict';
/**
 * Servicio central SensorCheck: API para la app Android + plataforma web.
 *
 * Variables de entorno:
 *   PUERTO                          (8080)
 *   SENSORCHECK_DB                  (./datos/sensorcheck.db)
 *   SENSORCHECK_CLAVES_DISPOSITIVO  claves separadas por comas (mín. 16 caracteres) — obligatoria
 *   SENSORCHECK_COOKIE_SEGURA=1     si el servicio se publica detrás de HTTPS
 */
const path = require('node:path');
const { crearApp } = require('./src/app');

const puerto = Number(process.env.PUERTO ?? 8080);
const { servidor, sinClaves, db } = crearApp({
  db: process.env.SENSORCHECK_DB ?? path.join(__dirname, 'datos', 'sensorcheck.db'),
  clavesDispositivo: (process.env.SENSORCHECK_CLAVES_DISPOSITIVO ?? '').split(',').map((s) => s.trim()),
  cookieSegura: process.env.SENSORCHECK_COOKIE_SEGURA === '1',
});

if (sinClaves) {
  console.warn('AVISO: SENSORCHECK_CLAVES_DISPOSITIVO no está definida (o sus claves tienen menos de 16 caracteres).');
  console.warn('       La app Android no podrá enviar revisiones hasta configurarla.');
}
const usuarios = db.prepare('SELECT COUNT(*) n FROM usuarios').get().n;
if (usuarios === 0) console.warn('AVISO: no hay administradores. Crea uno con: npm run crear-admin -- correo@dominio "Nombre"');

servidor.listen(puerto, () => console.log(`SensorCheck web escuchando en http://localhost:${puerto}`));
