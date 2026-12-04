'use strict';
/**
 * RF-20: generador PDF mínimo sin dependencias (PDF 1.4, Helvetica,
 * codificación WinAnsi para acentos y eñes). Suficiente para reportes
 * de texto con títulos, tablas simples y paginación.
 */
const { RESULTADOS, DECISIONES, ESTADOS_VALIDACION, agruparFicha } = require('./dominio');

// Anchos Helvetica (AFM estándar, 1/1000 em) para ASCII 32..126
const ANCHOS = [
  278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278,
  556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,
  1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778,
  667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,
  333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556,
  556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584,
];
const ESPECIALES = { '€': 0x80, '‚': 0x82, '„': 0x84, '…': 0x85, '‘': 0x91, '’': 0x92, '“': 0x93, '”': 0x94, '•': 0x95, '–': 0x96, '—': 0x97 };

/** Convierte a bytes WinAnsi (como cadena latin1). Lo no representable se sustituye por «?». */
function aWinAnsi(s) {
  let r = '';
  for (const ch of String(s)) {
    const c = ch.codePointAt(0);
    if (ESPECIALES[ch]) r += String.fromCharCode(ESPECIALES[ch]);
    else if ((c >= 32 && c < 127) || (c >= 160 && c <= 255)) r += ch;
    else if (c === 9) r += ' ';
    else r += '?';
  }
  return r;
}

function ancho(s, tam, negrita) {
  let total = 0;
  for (const ch of s) {
    const base = ch.normalize('NFD')[0];
    const c = base.charCodeAt(0);
    total += c >= 32 && c <= 126 ? ANCHOS[c - 32] : 556;
  }
  return (total / 1000) * tam * (negrita ? 1.08 : 1);
}

const escapar = (s) => s.replace(/[\\()]/g, (c) => `\\${c}`);

class DocumentoPdf {
  constructor({ titulo = 'Reporte', margen = 50 } = {}) {
    this.titulo = titulo;
    this.ancho = 595.28; // A4
    this.alto = 841.89;
    this.margen = margen;
    this.paginas = [];
    this.nuevaPagina();
  }

  nuevaPagina() {
    this.ops = [];
    this.paginas.push(this.ops);
    this.y = this.alto - this.margen;
  }

  #asegurar(alto) {
    if (this.y - alto < this.margen + 20) this.nuevaPagina();
  }

  /** Divide un texto en líneas que caben en el ancho disponible. */
  partir(texto, tam, negrita, anchoMax) {
    const lineas = [];
    for (const parrafo of String(texto).split(/\r?\n/)) {
      let actual = '';
      for (const palabra of parrafo.split(/\s+/).filter(Boolean)) {
        const prueba = actual ? `${actual} ${palabra}` : palabra;
        if (ancho(prueba, tam, negrita) <= anchoMax) {
          actual = prueba;
        } else {
          if (actual) lineas.push(actual);
          // Palabra más larga que la línea: se corta
          let resto = palabra;
          while (ancho(resto, tam, negrita) > anchoMax) {
            let i = resto.length;
            while (i > 1 && ancho(resto.slice(0, i), tam, negrita) > anchoMax) i--;
            lineas.push(resto.slice(0, i));
            resto = resto.slice(i);
          }
          actual = resto;
        }
      }
      lineas.push(actual);
    }
    return lineas;
  }

  #escribir(x, y, texto, tam, negrita, color) {
    const [r, g, b] = color;
    this.ops.push(`${r} ${g} ${b} rg BT /${negrita ? 'F2' : 'F1'} ${tam} Tf ${x.toFixed(2)} ${y.toFixed(2)} Td (${escapar(aWinAnsi(texto))}) Tj ET`);
  }

  texto(texto, { tam = 10, negrita = false, sangria = 0, color = [0.06, 0.1, 0.18], interlineado = 1.35 } = {}) {
    const x = this.margen + sangria;
    for (const linea of this.partir(texto, tam, negrita, this.ancho - this.margen - x)) {
      this.#asegurar(tam * interlineado);
      this.y -= tam * interlineado;
      this.#escribir(x, this.y, linea, tam, negrita, color);
    }
  }

  /** Fila con columnas de ancho fijo (fracciones del ancho útil); el texto se ajusta en cada celda. */
  fila(celdas, fracciones, { tam = 9.5, negrita = false, fondo = null } = {}) {
    const util = this.ancho - 2 * this.margen;
    const columnas = celdas.map((c, i) => this.partir(c, tam, negrita, util * fracciones[i] - 8));
    const total = Math.max(...columnas.map((c) => c.length));
    const altoLinea = tam * 1.3;
    let desde = 0;
    // Si la fila no cabe, se reparte en tramos que continúan en la página siguiente
    while (desde < total) {
      if (this.y - (altoLinea + 6) < this.margen + 20) this.nuevaPagina();
      const caben = Math.max(1, Math.floor((this.y - this.margen - 26) / altoLinea));
      const hasta = Math.min(total, desde + caben);
      const alto = (hasta - desde) * altoLinea + 6;
      if (fondo) {
        const [r, g, b] = fondo;
        this.ops.push(`${r} ${g} ${b} rg ${this.margen} ${(this.y - alto).toFixed(2)} ${util.toFixed(2)} ${alto.toFixed(2)} re f`);
      }
      let x = this.margen;
      columnas.forEach((col, i) => {
        col.slice(desde, hasta).forEach((linea, j) =>
          this.#escribir(x + 4, this.y - 1 - (j + 1) * altoLinea, linea, tam, negrita, [0.06, 0.1, 0.18]));
        x += util * fracciones[i];
      });
      this.y -= alto;
      desde = hasta;
    }
    this.ops.push(`0.8 0.84 0.88 RG 0.5 w ${this.margen} ${this.y.toFixed(2)} m ${(this.margen + util).toFixed(2)} ${this.y.toFixed(2)} l S`);
  }

  espacio(pt = 8) {
    this.y -= pt;
  }

  linea() {
    this.#asegurar(10);
    this.y -= 6;
    this.ops.push(`0 0.475 0.43 RG 1 w ${this.margen} ${this.y.toFixed(2)} m ${(this.ancho - this.margen).toFixed(2)} ${this.y.toFixed(2)} l S`);
    this.y -= 6;
  }

  /** @returns {Buffer} */
  finalizar() {
    const total = this.paginas.length;
    const objetos = [];
    const agregar = (contenido) => objetos.push(contenido) && objetos.length;

    const catalogo = agregar(null);
    const paginasObj = agregar(null);
    const f1 = agregar('<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>');
    const f2 = agregar('<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>');
    const hijos = [];
    this.paginas.forEach((ops, i) => {
      const pie = `0.27 0.31 0.37 rg BT /F1 8 Tf ${this.margen} 30 Td (${escapar(aWinAnsi(`${this.titulo} — página ${i + 1} de ${total}`))}) Tj ET`;
      const flujo = [...ops, pie].join('\n');
      const contenido = agregar(`<< /Length ${Buffer.byteLength(flujo, 'latin1')} >>\nstream\n${flujo}\nendstream`);
      hijos.push(agregar(`<< /Type /Page /Parent ${paginasObj} 0 R /MediaBox [0 0 ${this.ancho} ${this.alto}] ` +
        `/Resources << /Font << /F1 ${f1} 0 R /F2 ${f2} 0 R >> >> /Contents ${contenido} 0 R >>`));
    });
    objetos[catalogo - 1] = `<< /Type /Catalog /Pages ${paginasObj} 0 R >>`;
    objetos[paginasObj - 1] = `<< /Type /Pages /Kids [${hijos.map((h) => `${h} 0 R`).join(' ')}] /Count ${total} >>`;
    const info = agregar(`<< /Title (${escapar(aWinAnsi(this.titulo))}) /Producer (SensorCheck) >>`);

    let salida = '%PDF-1.4\n%\xE2\xE3\xCF\xD3\n';
    const desplazamientos = [];
    objetos.forEach((o, i) => {
      desplazamientos.push(Buffer.byteLength(salida, 'latin1'));
      salida += `${i + 1} 0 obj\n${o}\nendobj\n`;
    });
    const xref = Buffer.byteLength(salida, 'latin1');
    salida += `xref\n0 ${objetos.length + 1}\n0000000000 65535 f \n`;
    salida += desplazamientos.map((d) => `${String(d).padStart(10, '0')} 00000 n \n`).join('');
    salida += `trailer\n<< /Size ${objetos.length + 1} /Root ${catalogo} 0 R /Info ${info} 0 R >>\nstartxref\n${xref}\n%%EOF\n`;
    return Buffer.from(salida, 'latin1');
  }
}

const fechaLocal = (ms) => new Date(ms).toLocaleString('es-MX', { dateStyle: 'medium', timeStyle: 'short' });
const fechaHora = (ms) => (ms ? new Date(ms).toLocaleString('es-MX', { dateStyle: 'medium', timeStyle: 'medium' }) : '—');

/** Reporte de una revisión: solo las pruebas que contiene, con su evidencia. */
function reporteRevision(r) {
  const doc = new DocumentoPdf({ titulo: `SensorCheck · Revisión ${r.folio}` });
  doc.texto('SensorCheck — Reporte de revisión técnica', { tam: 16, negrita: true, color: [0, 0.475, 0.43] });
  doc.texto(`Folio ${r.folio}`, { tam: 12, negrita: true });
  doc.linea();
  const datos = [
    ['Cliente', r.cliente],
    ['Correo del cliente', r.cliente_correo || '—'],
    ['Número del cliente', r.cliente_telefono || '—'],
    ['Técnico responsable', r.tecnico],
    ['Fecha de la revisión', fechaHora(r.fecha)],
    ['Enviada desde el teléfono', fechaHora(r.enviada)],
    ['Recibida en el servidor', fechaHora(r.recibida)],
    ['Nombre del dispositivo', r.dispositivo_nombre || `${r.fabricante} ${r.modelo}`],
    ['Marca', r.marca || r.fabricante],
    ['Modelo', r.modelo],
    ['Fabricante', r.fabricante],
    ['Identificador del dispositivo', r.dispositivo_id],
    ['Versión de Android', `${r.version_android} (API ${r.nivel_api})`],
    ['Validación del registro', ESTADOS_VALIDACION[r.estado_validacion] ?? r.estado_validacion],
    ['Respuesta del cliente', DECISIONES[r.decision] + (r.decision_nota ? ` — ${r.decision_nota}` : '')],
  ];
  datos.forEach(([k, v]) => doc.fila([k, String(v ?? '')], [0.35, 0.65], { tam: 9.5 }));
  if (r.advertencias.length) {
    doc.espacio();
    doc.texto('Advertencias de validación', { tam: 11, negrita: true });
    r.advertencias.forEach((a) => doc.texto(`• ${a}`, { sangria: 8 }));
  }

  doc.espacio(10);
  doc.texto('Resultados de las pruebas realizadas', { tam: 12, negrita: true });
  const conteo = {};
  r.resultados.forEach((x) => { conteo[x.resultado] = (conteo[x.resultado] ?? 0) + 1; });
  doc.texto(Object.entries(conteo).map(([k, n]) => `${RESULTADOS[k]}: ${n}`).join(' · ') +
    ` (total ${r.resultados.length}). Solo se listan las pruebas incluidas en la revisión.`, { tam: 9 });
  doc.espacio(4);
  doc.fila(['Prueba', 'Resultado', 'Evidencia'], [0.25, 0.17, 0.58], { negrita: true, fondo: [0.72, 0.94, 0.91] });
  r.resultados.forEach((x) => doc.fila([x.nombre, RESULTADOS[x.resultado] ?? x.resultado, x.evidencia.join('\n')], [0.25, 0.17, 0.58], { tam: 8.5 }));

  const ficha = r.ficha ?? [];
  if (ficha.length) {
    doc.espacio(10);
    doc.texto('Ficha técnica del teléfono', { tam: 12, negrita: true });
    agruparFicha(ficha).forEach(([grupo, datos]) => {
      doc.espacio(3);
      doc.fila([grupo], [1], { tam: 9.5, negrita: true, fondo: [0.9, 0.93, 0.95] });
      datos.forEach((x) => doc.fila([x.nombre, x.valor], [0.35, 0.65], { tam: 8.5 }));
    });
  }

  doc.espacio(10);
  doc.texto('Observaciones', { tam: 12, negrita: true });
  doc.texto(r.observaciones || 'Sin observaciones.');
  if (r.observaciones !== r.observaciones_origen) {
    doc.texto(`Observaciones originales del técnico: ${r.observaciones_origen || '(vacías)'}`, { tam: 8.5, color: [0.27, 0.31, 0.37] });
  }

  doc.espacio(10);
  doc.texto('Trazabilidad', { tam: 12, negrita: true });
  r.auditoria.forEach((a) => doc.texto(`${fechaLocal(a.fecha)} · ${a.accion}${a.usuario ? ` · ${a.usuario}` : ''}`, { tam: 8.5 }));
  doc.espacio(14);
  doc.texto(`Generado el ${fechaLocal(Date.now())}. Los resultados corresponden exactamente a lo registrado por la aplicación SensorCheck.`, { tam: 8, color: [0.27, 0.31, 0.37] });
  return doc.finalizar();
}

module.exports = { DocumentoPdf, reporteRevision, aWinAnsi };
