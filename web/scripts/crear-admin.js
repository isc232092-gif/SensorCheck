'use strict';
/**
 * Crea un administrador de la plataforma web.
 *   npm run crear-admin -- correo@dominio "Nombre"
 * La contraseña se pide por teclado (o se toma de SENSORCHECK_CLAVE_ADMIN).
 */
const path = require('node:path');
const readline = require('node:readline');
const { abrir } = require('../src/db');
const { Autenticacion, MIN_CLAVE } = require('../src/auth');

async function pedirClave() {
  if (process.env.SENSORCHECK_CLAVE_ADMIN) return process.env.SENSORCHECK_CLAVE_ADMIN;
  const rl = readline.createInterface({ input: process.stdin, output: process.stdout, terminal: true });
  // Oculta lo que se escribe
  rl._writeToOutput = (s) => { if (s.includes('Contraseña')) rl.output.write(s); };
  const clave = await new Promise((r) => rl.question(`Contraseña (mín. ${MIN_CLAVE} caracteres): `, r));
  rl.close();
  process.stdout.write('\n');
  return clave;
}

(async () => {
  const [correo, nombre = ''] = process.argv.slice(2);
  if (!correo) {
    console.error('Uso: npm run crear-admin -- correo@dominio "Nombre"');
    process.exit(1);
  }
  const db = abrir(process.env.SENSORCHECK_DB ?? path.join(__dirname, '..', 'datos', 'sensorcheck.db'));
  try {
    new Autenticacion(db).crearUsuario(correo, nombre, await pedirClave());
    console.log(`Administrador ${correo} creado.`);
  } catch (e) {
    console.error(`No se pudo crear: ${e.message}`);
    process.exit(1);
  }
})();
