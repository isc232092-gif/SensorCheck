'use strict';
/**
 * RF-13: validación de las revisiones recibidas desde Android.
 * Los errores rechazan el registro (HTTP 422); las advertencias se
 * guardan junto a él y se muestran en la web, sin modificar los datos.
 */
const d = require('./dominio');

const esTexto = (v) => typeof v === 'string';
const esEntero = (v) => Number.isInteger(v);

function texto(errores, valor, campo, { requerido = true, max = d.MAX_TEXTO_CORTO } = {}) {
  if (!esTexto(valor)) {
    errores.push(`${campo}: debe ser texto`);
    return;
  }
  if (requerido && valor.trim() === '') errores.push(`${campo}: es obligatorio`);
  if (valor.length > max) errores.push(`${campo}: máximo ${max} caracteres`);
}

/**
 * @returns {{errores: string[], advertencias: string[]}}
 */
function validarRevision(carga, idRuta, ahora = Date.now()) {
  const errores = [];
  const advertencias = [];
  if (carga === null || typeof carga !== 'object' || Array.isArray(carga)) {
    return { errores: ['El cuerpo debe ser un objeto JSON'], advertencias };
  }
  if (carga.version !== 1) errores.push('version: se espera 1');
  if (!esTexto(carga.id) || !d.UUID.test(carga.id)) errores.push('id: debe ser un UUID');
  else if (idRuta !== undefined && carga.id !== idRuta) errores.push('id: no coincide con la dirección');
  if (!esTexto(carga.folio) || !d.FOLIO.test(carga.folio.trim())) {
    errores.push('folio: de 3 a 40 caracteres (letras, números, guion o guion bajo)');
  }
  if (!esTexto(carga.cliente) || carga.cliente.trim() === '') errores.push('cliente: es obligatorio');
  else if (!d.nombreClienteValido(carga.cliente)) {
    errores.push(`cliente: de 2 a ${d.MAX_NOMBRE_CLIENTE} letras (se permiten espacios, punto, apóstrofo y guion)`);
  }
  // Contacto del cliente: la app actual lo exige; las revisiones guardadas
  // antes de este campo llegan sin él y solo generan advertencia.
  if (carga.clienteCorreo === undefined || carga.clienteCorreo === '') {
    advertencias.push('Sin correo del cliente');
  } else if (!esTexto(carga.clienteCorreo) || carga.clienteCorreo.length > d.MAX_CORREO || !d.CORREO.test(carga.clienteCorreo.trim())) {
    errores.push('clienteCorreo: correo no válido');
  }
  if (carga.clienteTelefono === undefined || carga.clienteTelefono === '') {
    advertencias.push('Sin número telefónico del cliente');
  } else if (!esTexto(carga.clienteTelefono) || !d.telefonoValido(carga.clienteTelefono.trim())) {
    errores.push(`clienteTelefono: exactamente ${d.DIGITOS_TELEFONO} dígitos, sin espacios ni símbolos`);
  }
  texto(errores, carga.tecnico, 'tecnico');
  texto(errores, carga.observaciones ?? '', 'observaciones', { requerido: false, max: d.MAX_OBSERVACIONES });
  texto(errores, carga.versionApp ?? '', 'versionApp', { requerido: false, max: 40 });

  if (!esEntero(carga.fecha)) errores.push('fecha: debe ser milisegundos desde 1970');
  else if (carga.fecha < Date.UTC(2020, 0, 1) || carga.fecha > ahora + 24 * 3600 * 1000) {
    errores.push('fecha: fuera del rango permitido');
  }
  if (carga.enviada !== undefined) {
    if (!esEntero(carga.enviada)) errores.push('enviada: debe ser milisegundos desde 1970');
    else if (carga.enviada < Date.UTC(2020, 0, 1) || carga.enviada > ahora + 24 * 3600 * 1000) {
      errores.push('enviada: fuera del rango permitido');
    }
  }

  const disp = carga.dispositivo;
  if (!disp || typeof disp !== 'object') {
    errores.push('dispositivo: es obligatorio');
  } else {
    texto(errores, disp.id, 'dispositivo.id', { max: 64 });
    texto(errores, disp.fabricante, 'dispositivo.fabricante', { max: 100 });
    texto(errores, disp.modelo, 'dispositivo.modelo', { max: 100 });
    texto(errores, disp.versionAndroid, 'dispositivo.versionAndroid', { requerido: false, max: 20 });
    if (!esEntero(disp.nivelApi) || disp.nivelApi < 1 || disp.nivelApi > 100) {
      errores.push('dispositivo.nivelApi: entero entre 1 y 100');
    }
    if (disp.marca !== undefined) texto(errores, disp.marca, 'dispositivo.marca', { requerido: false, max: 100 });
    if (disp.ficha !== undefined) {
      if (!Array.isArray(disp.ficha) || disp.ficha.length > 120) {
        errores.push('dispositivo.ficha: lista de hasta 120 datos');
      } else {
        disp.ficha.forEach((f, i) => {
          const c = `dispositivo.ficha[${i}]`;
          if (!f || typeof f !== 'object') { errores.push(`${c}: debe ser un objeto`); return; }
          texto(errores, f.grupo, `${c}.grupo`, { max: 60 });
          texto(errores, f.nombre, `${c}.nombre`, { max: 80 });
          texto(errores, f.valor, `${c}.valor`, { max: 300 });
        });
      }
    }
  }

  const pruebas = carga.pruebas;
  if (!Array.isArray(pruebas) || pruebas.length === 0) {
    errores.push('pruebas: debe incluir al menos una prueba');
  } else if (pruebas.length > d.PRUEBAS.length) {
    errores.push(`pruebas: máximo ${d.PRUEBAS.length}`);
  } else {
    const vistas = new Set();
    pruebas.forEach((p, i) => {
      const c = `pruebas[${i}]`;
      if (!p || typeof p !== 'object') {
        errores.push(`${c}: debe ser un objeto`);
        return;
      }
      if (!d.PRUEBAS.includes(p.prueba)) errores.push(`${c}.prueba: desconocida (${String(p.prueba).slice(0, 30)})`);
      else if (vistas.has(p.prueba)) errores.push(`${c}.prueba: ${p.prueba} repetida`);
      else vistas.add(p.prueba);
      if (!(p.resultado in d.RESULTADOS)) errores.push(`${c}.resultado: no válido`);
      texto(errores, p.nombre, `${c}.nombre`, { max: 100 });
      texto(errores, p.recomendacion ?? '', `${c}.recomendacion`, { requerido: false, max: 1000 });
      if (!Array.isArray(p.evidencia) || p.evidencia.length > 50 ||
          !p.evidencia.every((e) => esTexto(e) && e.length <= 500)) {
        errores.push(`${c}.evidencia: lista de hasta 50 textos de 500 caracteres`);
        return;
      }
      // Coherencia: un resultado concluyente debe venir con evidencia
      if (['CORRECTO', 'FALLO'].includes(p.resultado) && p.evidencia.length === 0) {
        advertencias.push(`${p.nombre}: resultado «${d.RESULTADOS[p.resultado]}» sin evidencia`);
      }
      if (p.prueba === 'MULTITACTIL' && p.resultado === 'CORRECTO') {
        const m = p.evidencia.map((e) => /simultáneos detectados:\s*(\d+)/.exec(e)).find(Boolean);
        if (!m || Number(m[1]) < 5) {
          advertencias.push('Multitáctil: aprobada sin evidencia de 5 contactos simultáneos');
        }
      }
    });
  }
  return { errores, advertencias };
}

module.exports = { validarRevision };
