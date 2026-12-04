'use strict';
/**
 * Acceso a datos de revisiones (RF-14 historial, RF-16 consulta).
 * Devuelve exactamente lo almacenado: nunca completa pruebas que no
 * vinieron en la revisión.
 */
const crypto = require('node:crypto');
const { transaccion, normalizarNombre, nombreBaseDispositivo, nombreDispositivoLibre } = require('./db');

/** JSON canónico (claves ordenadas) para comparar envíos repetidos. */
function canonico(v) {
  if (Array.isArray(v)) return `[${v.map(canonico).join(',')}]`;
  if (v && typeof v === 'object') {
    return `{${Object.keys(v).sort().map((k) => `${JSON.stringify(k)}:${canonico(v[k])}`).join(',')}}`;
  }
  return JSON.stringify(v);
}
/**
 * Huella del contenido para detectar reenvíos. «enviada» se excluye: cada
 * reintento tras un corte de red lleva otra hora y no es un cambio de datos.
 */
const huella = (carga) => {
  const { enviada, ...contenido } = carga;
  return crypto.createHash('sha256').update(canonico(contenido)).digest('hex');
};

class Repositorio {
  constructor(db) {
    this.db = db;
  }

  /**
   * Registra una revisión validada. Idempotente por id:
   * - id nuevo → { estado: 'creada' }
   * - mismo id y mismo contenido → { estado: 'existente' } (reenvío tras corte de red)
   * - mismo id con otro contenido, o folio usado por otra revisión → { estado: 'conflicto', motivo }
   */
  registrar(carga, advertencias, ahora = Date.now()) {
    const h = huella(carga);
    return transaccion(this.db, () => {
      const previa = this.db.prepare('SELECT huella FROM revisiones WHERE id = ?').get(carga.id);
      if (previa) {
        return previa.huella === h
          ? { estado: 'existente' }
          : { estado: 'conflicto', motivo: 'La revisión ya existe con un contenido distinto' };
      }
      const folio = carga.folio.trim();
      const conFolio = this.db.prepare('SELECT id FROM revisiones WHERE folio = ?').get(folio);
      if (conFolio) return { estado: 'conflicto', motivo: `El folio ${folio} ya pertenece a otra revisión` };

      const dsp = carga.dispositivo;
      // Mismo teléfono (mismo id) conserva su nombre; otro teléfono del mismo modelo recibe «(2)», «(3)»…
      const conocido = this.db.prepare('SELECT nombre FROM dispositivos WHERE id = ?').get(dsp.id);
      const nombreDispositivo = conocido?.nombre ||
        nombreDispositivoLibre(this.db, nombreBaseDispositivo({ marca: dsp.marca, fabricante: dsp.fabricante, modelo: dsp.modelo }));
      this.db.prepare(`
        INSERT INTO dispositivos (id, fabricante, modelo, version_android, nivel_api, primera_vez, ultima_vez, marca, nombre)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT(id) DO UPDATE SET fabricante = excluded.fabricante, modelo = excluded.modelo,
          marca = CASE WHEN excluded.marca <> '' THEN excluded.marca ELSE marca END,
          nombre = CASE WHEN nombre <> '' THEN nombre ELSE excluded.nombre END,
          version_android = CASE WHEN excluded.ultima_vez >= ultima_vez THEN excluded.version_android ELSE version_android END,
          nivel_api = CASE WHEN excluded.ultima_vez >= ultima_vez THEN excluded.nivel_api ELSE nivel_api END,
          primera_vez = MIN(primera_vez, excluded.primera_vez), ultima_vez = MAX(ultima_vez, excluded.ultima_vez)
      `).run(dsp.id, dsp.fabricante.trim(), dsp.modelo.trim(), dsp.versionAndroid ?? '', dsp.nivelApi, carga.fecha, carga.fecha, (dsp.marca ?? '').trim(), nombreDispositivo);

      const nombreCliente = carga.cliente.trim().replace(/\s+/g, ' ');
      const norm = normalizarNombre(nombreCliente);
      this.db.prepare('INSERT INTO clientes (nombre, nombre_normalizado, creado) VALUES (?, ?, ?) ON CONFLICT(nombre_normalizado) DO NOTHING')
        .run(nombreCliente, norm, ahora);
      const cliente = this.db.prepare('SELECT id FROM clientes WHERE nombre_normalizado = ?').get(norm);
      const correo = (carga.clienteCorreo ?? '').trim().toLowerCase();
      const telefono = (carga.clienteTelefono ?? '').trim();
      // El contacto del cliente se actualiza con el de su revisión más reciente
      if (correo || telefono) {
        const ultima = this.db.prepare('SELECT MAX(fecha) f FROM revisiones WHERE cliente_id = ?').get(cliente.id).f;
        if (ultima == null || carga.fecha >= ultima) {
          this.db.prepare(`UPDATE clientes SET correo = CASE WHEN ? <> '' THEN ? ELSE correo END,
            telefono = CASE WHEN ? <> '' THEN ? ELSE telefono END WHERE id = ?`).run(correo, correo, telefono, telefono, cliente.id);
        }
      }

      const obs = (carga.observaciones ?? '').trim();
      this.db.prepare(`
        INSERT INTO revisiones (id, folio, dispositivo_id, cliente_id, tecnico, fecha, observaciones_origen, observaciones,
          version_android, nivel_api, version_app, recibida, huella, estado_validacion, advertencias, carga,
          cliente_correo, cliente_telefono, enviada)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
      `).run(
        carga.id, folio, dsp.id, cliente.id, carga.tecnico.trim(), carga.fecha, obs, obs,
        dsp.versionAndroid ?? '', dsp.nivelApi, carga.versionApp ?? '', ahora, h,
        advertencias.length ? 'CON_ADVERTENCIAS' : 'VALIDADA', JSON.stringify(advertencias), JSON.stringify(carga),
        correo, telefono, Number.isInteger(carga.enviada) ? carga.enviada : null,
      );
      const insertar = this.db.prepare(`
        INSERT INTO resultados (revision_id, orden, prueba, nombre, resultado, evidencia, recomendacion)
        VALUES (?, ?, ?, ?, ?, ?, ?)`);
      carga.pruebas.forEach((p, i) => insertar.run(
        carga.id, i, p.prueba, p.nombre, p.resultado, JSON.stringify(p.evidencia), p.recomendacion ?? '',
      ));
      this.db.prepare('INSERT INTO auditoria (revision_id, usuario_id, fecha, accion) VALUES (?, NULL, ?, ?)')
        .run(carga.id, ahora, 'Recibida desde Android');
      return { estado: 'creada', dispositivo: nombreDispositivo };
    });
  }

  estadisticas() {
    const uno = (sql) => this.db.prepare(sql).get().n;
    return {
      revisiones: uno('SELECT COUNT(*) n FROM revisiones'),
      dispositivos: uno('SELECT COUNT(*) n FROM dispositivos'),
      clientes: uno('SELECT COUNT(*) n FROM clientes'),
      pendientesDecision: uno("SELECT COUNT(*) n FROM revisiones WHERE decision = 'PENDIENTE'"),
      conAdvertencias: uno("SELECT COUNT(*) n FROM revisiones WHERE estado_validacion = 'CON_ADVERTENCIAS'"),
    };
  }

  /** Consulta base de listados con conteo de resultados. */
  #listado(where, params, limite = 200) {
    return this.db.prepare(`
      SELECT r.id, r.folio, r.fecha, r.recibida, r.tecnico, r.decision, r.estado_validacion,
             r.version_android, c.id AS cliente_id, c.nombre AS cliente,
             d.id AS dispositivo_id, d.fabricante, d.modelo, d.nombre AS dispositivo_nombre,
             (SELECT COUNT(*) FROM resultados x WHERE x.revision_id = r.id) AS total,
             (SELECT COUNT(*) FROM resultados x WHERE x.revision_id = r.id AND x.resultado = 'CORRECTO') AS correctas,
             (SELECT COUNT(*) FROM resultados x WHERE x.revision_id = r.id AND x.resultado IN ('FALLO','SIN_RESPUESTA')) AS fallidas
      FROM revisiones r JOIN clientes c ON c.id = r.cliente_id JOIN dispositivos d ON d.id = r.dispositivo_id
      ${where} ORDER BY r.fecha DESC LIMIT ${Number(limite)}
    `).all(...params);
  }

  recientes(n = 20) {
    return this.#listado('', [], n);
  }

  /** RF-16: listado de registros con filtros de estado. */
  registros({ validacion, decision } = {}) {
    const cond = [];
    const params = [];
    if (validacion) { cond.push('r.estado_validacion = ?'); params.push(validacion); }
    if (decision) { cond.push('r.decision = ?'); params.push(decision); }
    return this.#listado(cond.length ? `WHERE ${cond.join(' AND ')}` : '', params, 500);
  }

  buscar(q) {
    const t = `%${q.replace(/[\\%_]/g, (c) => `\\${c}`)}%`;
    const n = `%${normalizarNombre(q).replace(/[\\%_]/g, (c) => `\\${c}`)}%`;
    return {
      clientes: this.db.prepare(`
        SELECT c.id, c.nombre, COUNT(r.id) AS revisiones, MAX(r.fecha) AS ultima
        FROM clientes c LEFT JOIN revisiones r ON r.cliente_id = c.id
        WHERE c.nombre_normalizado LIKE ? ESCAPE '\\' GROUP BY c.id ORDER BY c.nombre LIMIT 50`).all(n),
      dispositivos: this.db.prepare(`
        SELECT d.*, COUNT(r.id) AS revisiones FROM dispositivos d LEFT JOIN revisiones r ON r.dispositivo_id = d.id
        WHERE d.id LIKE ? ESCAPE '\\' OR d.modelo LIKE ? ESCAPE '\\' OR d.fabricante LIKE ? ESCAPE '\\'
           OR (d.fabricante || ' ' || d.modelo) LIKE ? ESCAPE '\\' OR d.nombre LIKE ? ESCAPE '\\'
        GROUP BY d.id ORDER BY d.ultima_vez DESC LIMIT 50`).all(t, t, t, t, t),
      revisiones: this.#listado("WHERE r.folio LIKE ? ESCAPE '\\'", [t], 50),
    };
  }

  cliente(id) {
    const c = this.db.prepare('SELECT * FROM clientes WHERE id = ?').get(id);
    if (!c) return null;
    return { ...c, revisiones: this.#listado('WHERE r.cliente_id = ?', [id]) };
  }

  /** RF-14: historial completo de un dispositivo. */
  dispositivo(id) {
    const d = this.db.prepare('SELECT * FROM dispositivos WHERE id = ?').get(id);
    if (!d) return null;
    return { ...d, revisiones: this.#listado('WHERE r.dispositivo_id = ?', [id]) };
  }

  revision(id) {
    const r = this.db.prepare(`
      SELECT r.*, c.nombre AS cliente, d.fabricante, d.modelo, d.marca, d.nombre AS dispositivo_nombre, u.nombre AS decision_por
      FROM revisiones r JOIN clientes c ON c.id = r.cliente_id JOIN dispositivos d ON d.id = r.dispositivo_id
      LEFT JOIN usuarios u ON u.id = r.decision_usuario WHERE r.id = ?`).get(id);
    if (!r) return null;
    r.advertencias = JSON.parse(r.advertencias);
    // Ficha tal como llegó en esta revisión (no las de una posterior)
    const disp = JSON.parse(r.carga).dispositivo ?? {};
    r.ficha = Array.isArray(disp.ficha) ? disp.ficha : [];
    r.marca = disp.marca ?? '';
    r.resultados = this.db.prepare('SELECT * FROM resultados WHERE revision_id = ? ORDER BY orden').all(id)
      .map((x) => ({ ...x, evidencia: JSON.parse(x.evidencia) }));
    r.auditoria = this.db.prepare(`
      SELECT a.*, u.nombre AS usuario FROM auditoria a LEFT JOIN usuarios u ON u.id = a.usuario_id
      WHERE a.revision_id = ? ORDER BY a.fecha, a.id`).all(id);
    return r;
  }

  /** Edición de observaciones con trazabilidad: guarda valor anterior, nuevo, usuario y fecha. */
  editarObservaciones(id, texto, usuarioId, ahora = Date.now()) {
    return transaccion(this.db, () => {
      const r = this.db.prepare('SELECT observaciones FROM revisiones WHERE id = ?').get(id);
      if (!r) return false;
      if (r.observaciones === texto) return true;
      this.db.prepare('UPDATE revisiones SET observaciones = ? WHERE id = ?').run(texto, id);
      this.db.prepare(`INSERT INTO auditoria (revision_id, usuario_id, fecha, accion, campo, anterior, nuevo)
        VALUES (?, ?, ?, 'Observaciones editadas', 'observaciones', ?, ?)`).run(id, usuarioId, ahora, r.observaciones, texto);
      return true;
    });
  }

  /** Aceptación o rechazo del cliente, con trazabilidad. */
  registrarDecision(id, decision, nota, usuarioId, ahora = Date.now()) {
    return transaccion(this.db, () => {
      const r = this.db.prepare('SELECT decision, decision_nota FROM revisiones WHERE id = ?').get(id);
      if (!r) return false;
      this.db.prepare('UPDATE revisiones SET decision = ?, decision_nota = ?, decision_fecha = ?, decision_usuario = ? WHERE id = ?')
        .run(decision, nota, ahora, usuarioId, id);
      this.db.prepare(`INSERT INTO auditoria (revision_id, usuario_id, fecha, accion, campo, anterior, nuevo)
        VALUES (?, ?, ?, 'Decisión del cliente', 'decision', ?, ?)`)
        .run(id, usuarioId, ahora, `${r.decision}${r.decision_nota ? ` — ${r.decision_nota}` : ''}`, `${decision}${nota ? ` — ${nota}` : ''}`);
      return true;
    });
  }
}

module.exports = { Repositorio, huella, canonico };
