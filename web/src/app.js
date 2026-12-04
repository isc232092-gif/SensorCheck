'use strict';
const http = require('node:http');
const fs = require('node:fs');
const path = require('node:path');
const { abrir } = require('./db');
const { Repositorio } = require('./repositorio');
const { Autenticacion, igualSeguro } = require('./auth');
const { validarRevision } = require('./validacion');
const { reporteRevision } = require('./pdf');
const { DECISIONES, MAX_OBSERVACIONES } = require('./dominio');
const vistas = require('./vistas');

const LIMITE_CUERPO = 1024 * 1024;
const CSS = fs.readFileSync(path.join(__dirname, '..', 'public', 'estilos.css'));

class ErrorHttp extends Error {
  constructor(codigo, mensaje) {
    super(mensaje);
    this.codigo = codigo;
  }
}

function leerCuerpo(req) {
  return new Promise((resolve, reject) => {
    const partes = [];
    let total = 0;
    req.on('data', (c) => {
      total += c.length;
      if (total > LIMITE_CUERPO) {
        reject(new ErrorHttp(413, 'Cuerpo demasiado grande'));
        req.destroy();
      } else partes.push(c);
    });
    req.on('end', () => resolve(Buffer.concat(partes).toString('utf8')));
    req.on('error', reject);
  });
}

function cookies(req) {
  return Object.fromEntries((req.headers.cookie ?? '').split(';').map((c) => c.trim().split('='))
    .filter(([k, v]) => k && v).map(([k, v]) => [k, decodeURIComponent(v)]));
}

/**
 * @param {object} opciones
 * @param {string} opciones.db ruta de la base de datos (':memory:' en pruebas)
 * @param {string[]} opciones.clavesDispositivo claves aceptadas en X-Clave-Dispositivo
 * @param {boolean} [opciones.cookieSegura] añade Secure a la cookie (detrás de HTTPS)
 */
function crearApp({ db: rutaDb, clavesDispositivo, cookieSegura = false }) {
  const db = abrir(rutaDb);
  const repo = new Repositorio(db);
  const auth = new Autenticacion(db);
  const claves = (clavesDispositivo ?? []).filter((c) => c && c.length >= 16);

  const cabecerasSeguridad = {
    'X-Content-Type-Options': 'nosniff',
    'X-Frame-Options': 'DENY',
    'Referrer-Policy': 'same-origin',
    'Content-Security-Policy': "default-src 'self'; style-src 'self'; script-src 'none'; form-action 'self'; frame-ancestors 'none'",
  };

  function enviar(res, codigo, cuerpo, tipo = 'text/html; charset=utf-8', extra = {}) {
    res.writeHead(codigo, { 'Content-Type': tipo, 'Cache-Control': 'no-store', ...cabecerasSeguridad, ...extra });
    res.end(cuerpo);
  }
  const json = (res, codigo, obj) => enviar(res, codigo, JSON.stringify(obj), 'application/json; charset=utf-8');
  const redirigir = (res, a, extra = {}) => { res.writeHead(303, { Location: a, ...cabecerasSeguridad, ...extra }); res.end(); };

  // ---- API para la app Android (RF-12, RF-13) ----
  async function api(req, res, url) {
    if (req.method === 'GET' && url.pathname === '/api/v1/salud') return json(res, 200, { estado: 'ok' });
    const m = /^\/api\/v1\/revisiones\/([^/]+)$/.exec(url.pathname);
    if (!m) return json(res, 404, { error: 'Ruta no encontrada' });
    if (req.method !== 'PUT') return json(res, 405, { error: 'Usa PUT' });
    const clave = req.headers['x-clave-dispositivo'];
    if (!clave || !claves.some((c) => igualSeguro(c, clave))) return json(res, 401, { error: 'Clave de dispositivo no válida' });
    if (!/^application\/json/i.test(req.headers['content-type'] ?? '')) return json(res, 415, { error: 'Se espera application/json' });

    let carga;
    try {
      carga = JSON.parse(await leerCuerpo(req));
    } catch (e) {
      if (e instanceof ErrorHttp) throw e;
      return json(res, 400, { error: 'JSON mal formado' });
    }
    const id = decodeURIComponent(m[1]);
    const { errores, advertencias } = validarRevision(carga, id);
    if (errores.length) return json(res, 422, { error: 'Revisión no válida', errores });
    const r = repo.registrar(carga, advertencias);
    if (r.estado === 'conflicto') return json(res, 409, { error: r.motivo });
    return json(res, r.estado === 'creada' ? 201 : 200, { estado: r.estado, id, advertencias, ...(r.dispositivo ? { dispositivo: r.dispositivo } : {}) });
  }

  // ---- Plataforma web ----
  async function web(req, res, url) {
    const ip = req.socket.remoteAddress ?? '';
    const token = cookies(req).sc_sesion;
    const sesion = auth.sesion(token);
    const opcionesCookie = `Path=/; HttpOnly; SameSite=Lax${cookieSegura ? '; Secure' : ''}`;

    if (url.pathname === '/login') {
      if (req.method === 'GET') return sesion ? redirigir(res, '/') : enviar(res, 200, vistas.login());
      if (req.method === 'POST') {
        const f = new URLSearchParams(await leerCuerpo(req));
        if (auth.bloqueado(ip)) return enviar(res, 429, vistas.login({ error: 'Demasiados intentos. Espera 15 minutos.', correo: f.get('correo') }));
        const nuevo = auth.iniciarSesion(f.get('correo') ?? '', f.get('clave') ?? '', ip);
        if (!nuevo) return enviar(res, 401, vistas.login({ error: 'Correo o contraseña incorrectos', correo: f.get('correo') }));
        return redirigir(res, '/', { 'Set-Cookie': `sc_sesion=${nuevo}; ${opcionesCookie}; Max-Age=${8 * 3600}` });
      }
    }
    if (!sesion) return redirigir(res, '/login');

    let formulario = null;
    if (req.method === 'POST') {
      formulario = new URLSearchParams(await leerCuerpo(req));
      if (!igualSeguro(formulario.get('csrf') ?? '', sesion.csrf)) throw new ErrorHttp(403, 'Formulario caducado o no válido. Recarga la página.');
    } else if (req.method !== 'GET') {
      throw new ErrorHttp(405, 'Método no permitido');
    }

    const p = url.pathname;
    let m;
    if (p === '/salir' && formulario) {
      auth.cerrarSesion(token);
      return redirigir(res, '/login', { 'Set-Cookie': `sc_sesion=; ${opcionesCookie}; Max-Age=0` });
    }
    if (p === '/' && !formulario) return enviar(res, 200, vistas.panel(repo.estadisticas(), repo.recientes(), sesion));
    if (p === '/buscar' && !formulario) {
      const q = (url.searchParams.get('q') ?? '').trim().slice(0, 100);
      return enviar(res, 200, vistas.busqueda(q, q ? repo.buscar(q) : null, sesion));
    }
    if (p === '/registros' && !formulario) {
      const validacion = url.searchParams.get('validacion') || undefined;
      const decision = url.searchParams.get('decision') || undefined;
      return enviar(res, 200, vistas.registros(repo.registros({ validacion, decision }), { validacion, decision }, sesion));
    }
    if ((m = /^\/clientes\/(\d+)$/.exec(p)) && !formulario) {
      const c = repo.cliente(Number(m[1]));
      if (!c) throw new ErrorHttp(404, 'Cliente no encontrado');
      return enviar(res, 200, vistas.cliente(c, sesion));
    }
    if ((m = /^\/dispositivos\/([^/]+)$/.exec(p)) && !formulario) {
      const d = repo.dispositivo(decodeURIComponent(m[1]));
      if (!d) throw new ErrorHttp(404, 'Dispositivo no encontrado');
      return enviar(res, 200, vistas.dispositivo(d, sesion));
    }
    if (p === '/comparar' && !formulario) {
      const sel = url.searchParams.getAll('sel');
      const ids = sel.length ? sel : [url.searchParams.get('a'), url.searchParams.get('b')].filter(Boolean);
      if (ids.length !== 2) throw new ErrorHttp(400, 'Selecciona exactamente dos revisiones para comparar');
      const [x, y] = ids.map((i) => repo.revision(i));
      if (!x || !y) throw new ErrorHttp(404, 'Revisión no encontrada');
      if (x.dispositivo_id !== y.dispositivo_id) throw new ErrorHttp(400, 'Solo pueden compararse revisiones del mismo dispositivo');
      const [a, b] = x.fecha <= y.fecha ? [x, y] : [y, x];
      return enviar(res, 200, vistas.comparacion(a, b, sesion));
    }
    if ((m = /^\/revisiones\/([^/]+)(\/pdf|\/observaciones|\/decision)?$/.exec(p))) {
      const id = decodeURIComponent(m[1]);
      const accion = m[2];
      const r = repo.revision(id);
      if (!r) throw new ErrorHttp(404, 'Revisión no encontrada');
      if (!accion && !formulario) {
        const avisos = { obs: 'Observaciones guardadas', dec: 'Respuesta del cliente registrada' };
        return enviar(res, 200, vistas.revision(r, sesion, avisos[url.searchParams.get('ok')]));
      }
      if (accion === '/pdf' && !formulario) {
        const nombre = `revision-${r.folio.replace(/[^A-Za-z0-9_-]/g, '')}.pdf`;
        return enviar(res, 200, reporteRevision(r), 'application/pdf', { 'Content-Disposition': `attachment; filename="${nombre}"` });
      }
      if (accion === '/observaciones' && formulario) {
        const texto = (formulario.get('observaciones') ?? '').replace(/\r\n/g, '\n').trim();
        if (texto.length > MAX_OBSERVACIONES) throw new ErrorHttp(400, `Máximo ${MAX_OBSERVACIONES} caracteres`);
        repo.editarObservaciones(id, texto, sesion.usuario_id);
        return redirigir(res, `/revisiones/${encodeURIComponent(id)}?ok=obs`);
      }
      if (accion === '/decision' && formulario) {
        const decision = formulario.get('decision');
        if (!(decision in DECISIONES)) throw new ErrorHttp(400, 'Decisión no válida');
        const nota = (formulario.get('nota') ?? '').trim().slice(0, 300) || null;
        repo.registrarDecision(id, decision, nota, sesion.usuario_id);
        return redirigir(res, `/revisiones/${encodeURIComponent(id)}?ok=dec`);
      }
    }
    throw new ErrorHttp(404, 'Página no encontrada');
  }

  const servidor = http.createServer(async (req, res) => {
    const url = new URL(req.url, 'http://localhost');
    const esApi = url.pathname.startsWith('/api/');
    try {
      if (url.pathname === '/estilos.css') return enviar(res, 200, CSS, 'text/css; charset=utf-8', { 'Cache-Control': 'max-age=3600' });
      if (esApi) return await api(req, res, url);
      return await web(req, res, url);
    } catch (e) {
      const codigo = e instanceof ErrorHttp ? e.codigo : 500;
      if (codigo === 500) console.error(e);
      const mensaje = codigo === 500 ? 'Error interno del servidor' : e.message;
      if (res.headersSent) return res.end();
      if (esApi) return json(res, codigo, { error: mensaje });
      return enviar(res, codigo, vistas.error(codigo, mensaje, auth.sesion(cookies(req).sc_sesion)));
    }
  });

  return { servidor, db, repo, auth, sinClaves: claves.length === 0 };
}

module.exports = { crearApp };
