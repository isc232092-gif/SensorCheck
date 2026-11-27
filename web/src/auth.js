'use strict';
/**
 * RF-22: acceso a la plataforma web con correo y contraseña.
 * Contraseñas con scrypt + sal; sesiones con token aleatorio en cookie
 * HttpOnly/SameSite=Lax y token CSRF por sesión para los formularios.
 */
const crypto = require('node:crypto');

const DURACION_SESION_MS = 8 * 3600 * 1000;
const MIN_CLAVE = 10;

function hashClave(clave) {
  const sal = crypto.randomBytes(16);
  const h = crypto.scryptSync(clave, sal, 64, { N: 16384, r: 8, p: 1 });
  return `scrypt$16384$${sal.toString('base64')}$${h.toString('base64')}`;
}

function verificarClave(clave, guardado) {
  const [alg, n, sal, h] = String(guardado).split('$');
  if (alg !== 'scrypt') return false;
  const esperado = Buffer.from(h, 'base64');
  const calc = crypto.scryptSync(clave, Buffer.from(sal, 'base64'), esperado.length, { N: Number(n), r: 8, p: 1 });
  return crypto.timingSafeEqual(calc, esperado);
}

/** Comparación en tiempo constante de textos (claves de dispositivo, CSRF). */
function igualSeguro(a, b) {
  const x = Buffer.from(String(a));
  const y = Buffer.from(String(b));
  return x.length === y.length && crypto.timingSafeEqual(x, y);
}

class Autenticacion {
  constructor(db) {
    this.db = db;
    /** Intentos fallidos por IP: { n, desde }. Limita ataques de fuerza bruta. */
    this.fallos = new Map();
  }

  crearUsuario(correo, nombre, clave) {
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(correo)) throw new Error('Correo no válido');
    if (typeof clave !== 'string' || clave.length < MIN_CLAVE) {
      throw new Error(`La contraseña debe tener al menos ${MIN_CLAVE} caracteres`);
    }
    this.db.prepare('INSERT INTO usuarios (correo, nombre, hash, creado) VALUES (?, ?, ?, ?)')
      .run(correo.trim(), nombre.trim() || correo.trim(), hashClave(clave), Date.now());
  }

  bloqueado(ip, ahora = Date.now()) {
    const f = this.fallos.get(ip);
    if (!f) return false;
    if (ahora - f.desde > 15 * 60 * 1000) {
      this.fallos.delete(ip);
      return false;
    }
    return f.n >= 10;
  }

  /** @returns token de sesión o null. */
  iniciarSesion(correo, clave, ip, ahora = Date.now()) {
    if (this.bloqueado(ip, ahora)) return null;
    const u = this.db.prepare('SELECT * FROM usuarios WHERE correo = ?').get(String(correo).trim());
    // Se calcula el hash aunque el usuario no exista para no revelar qué correos existen
    const ok = u ? verificarClave(String(clave), u.hash) : (hashClave('x'), false);
    if (!ok) {
      const f = this.fallos.get(ip) ?? { n: 0, desde: ahora };
      f.n += 1;
      this.fallos.set(ip, f);
      return null;
    }
    this.fallos.delete(ip);
    const token = crypto.randomBytes(32).toString('base64url');
    const csrf = crypto.randomBytes(24).toString('base64url');
    this.db.prepare('DELETE FROM sesiones WHERE expira < ?').run(ahora);
    this.db.prepare('INSERT INTO sesiones (token, usuario_id, csrf, expira) VALUES (?, ?, ?, ?)')
      .run(token, u.id, csrf, ahora + DURACION_SESION_MS);
    return token;
  }

  sesion(token, ahora = Date.now()) {
    if (!token) return null;
    const s = this.db.prepare(`
      SELECT s.token, s.csrf, s.expira, u.id AS usuario_id, u.nombre, u.correo
      FROM sesiones s JOIN usuarios u ON u.id = s.usuario_id WHERE s.token = ?`).get(token);
    if (!s || s.expira < ahora) return null;
    return s;
  }

  cerrarSesion(token) {
    this.db.prepare('DELETE FROM sesiones WHERE token = ?').run(String(token));
  }
}

module.exports = { Autenticacion, hashClave, verificarClave, igualSeguro, MIN_CLAVE };
