'use strict';
/**
 * Páginas HTML renderizadas en el servidor. Todo valor variable pasa por
 * esc() para evitar inyección de HTML.
 */
const {
  RESULTADOS, RANGO, DECISIONES, ESTADOS_VALIDACION, MAX_OBSERVACIONES, PRUEBAS, agruparFicha,
} = require('./dominio');

const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const fecha = (ms) => (ms ? new Date(ms).toLocaleString('es-MX', { dateStyle: 'medium', timeStyle: 'short' }) : '—');
/** Con segundos: para la hora exacta de envío y recepción. */
const fechaHora = (ms) => (ms ? new Date(ms).toLocaleString('es-MX', { dateStyle: 'medium', timeStyle: 'medium' }) : '—');
const chipResultado = (r) => `<span class="chip r-${esc(r)}">${esc(RESULTADOS[r] ?? r)}</span>`;
const chipDecision = (d) => `<span class="chip d-${esc(d)}">${esc(DECISIONES[d] ?? d)}</span>`;
const chipValidacion = (v) => `<span class="chip v-${esc(v)}">${esc(ESTADOS_VALIDACION[v] ?? v)}</span>`;
const enc = encodeURIComponent;

function pagina(titulo, cuerpo, sesion) {
  const nav = sesion ? `
    <nav>
      <a href="/">Panel</a>
      <a href="/buscar">Buscar</a>
      <a href="/registros">Registros</a>
      <span class="muted">${esc(sesion.nombre)}</span>
      <form method="post" action="/salir" class="en-linea">
        <input type="hidden" name="csrf" value="${esc(sesion.csrf)}">
        <button class="enlace" type="submit">Salir</button>
      </form>
    </nav>` : '';
  return `<!doctype html>
<html lang="es"><head>
<meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>${esc(titulo)} · SensorCheck</title>
<link rel="stylesheet" href="/estilos.css">
</head><body>
<header class="barra"><div class="contenido"><a class="marca" href="/">SensorCheck</a>${nav}</div></header>
<main>${cuerpo}</main>
</body></html>`;
}

function login({ error, correo = '' } = {}) {
  return pagina('Iniciar sesión', `
  <div class="tarjeta login">
    <h1>Iniciar sesión</h1>
    <p class="sub">Plataforma de administración de revisiones</p>
    ${error ? `<div class="error">${esc(error)}</div>` : ''}
    <form method="post" action="/login">
      <label for="correo">Correo</label>
      <input id="correo" name="correo" type="email" autocomplete="username" required value="${esc(correo)}">
      <label for="clave">Contraseña</label>
      <input id="clave" name="clave" type="password" autocomplete="current-password" required>
      <button type="submit">Entrar</button>
    </form>
  </div>`);
}

function tablaRevisiones(lista, { cliente = true, dispositivo = true, comparar = false } = {}) {
  if (!lista.length) return '<p class="muted">No hay revisiones.</p>';
  const filas = lista.map((r) => `<tr>
    ${comparar ? `<td><input type="checkbox" name="sel" value="${esc(r.id)}" aria-label="Comparar ${esc(r.folio)}"></td>` : ''}
    <td><a href="/revisiones/${enc(r.id)}">${esc(r.folio)}</a></td>
    <td>${esc(fecha(r.fecha))}</td>
    ${cliente ? `<td><a href="/clientes/${enc(r.cliente_id)}">${esc(r.cliente)}</a></td>` : ''}
    ${dispositivo ? `<td><a href="/dispositivos/${enc(r.dispositivo_id)}">${esc(r.dispositivo_nombre || `${r.fabricante} ${r.modelo}`)}</a></td>` : ''}
    <td>${esc(r.tecnico)}</td>
    <td>${r.correctas}/${r.total} correctas${r.fallidas ? ` · <span class="cambio-empeora">${r.fallidas} con fallo</span>` : ''}</td>
    <td>${chipValidacion(r.estado_validacion)}</td>
    <td>${chipDecision(r.decision)}</td>
  </tr>`).join('');
  return `<div class="tabla"><table>
    <thead><tr>${comparar ? '<th></th>' : ''}<th>Folio</th><th>Fecha</th>${cliente ? '<th>Cliente</th>' : ''}${dispositivo ? '<th>Dispositivo</th>' : ''}<th>Técnico</th><th>Pruebas</th><th>Registro</th><th>Cliente respondió</th></tr></thead>
    <tbody>${filas}</tbody></table></div>`;
}

function formularioBusqueda(q = '') {
  return `<form class="linea" method="get" action="/buscar" role="search">
    <input type="search" name="q" value="${esc(q)}" placeholder="Cliente, modelo, fabricante, id de dispositivo o folio" aria-label="Buscar">
    <button type="submit">Buscar</button>
  </form>`;
}

function panel(est, recientes, sesion) {
  return pagina('Panel', `
  <h1>Panel</h1>
  <p class="sub">Revisiones recibidas desde la aplicación Android</p>
  ${formularioBusqueda()}
  <h2>Resumen</h2>
  <div class="cifras">
    <div class="cifra"><b>${est.revisiones}</b><span>revisiones</span></div>
    <div class="cifra"><b>${est.dispositivos}</b><span>dispositivos</span></div>
    <div class="cifra"><b>${est.clientes}</b><span>clientes</span></div>
    <div class="cifra"><b>${est.pendientesDecision}</b><span><a href="/registros?decision=PENDIENTE">pendientes de respuesta</a></span></div>
    <div class="cifra"><b>${est.conAdvertencias}</b><span><a href="/registros?validacion=CON_ADVERTENCIAS">con advertencias</a></span></div>
  </div>
  <h2>Últimas revisiones</h2>
  ${tablaRevisiones(recientes)}`, sesion);
}

function busqueda(q, res, sesion) {
  const cuerpo = !q ? '<p class="muted">Escribe un término para buscar.</p>' : `
  <h2>Clientes (${res.clientes.length})</h2>
  ${res.clientes.length ? `<div class="tabla"><table><thead><tr><th>Cliente</th><th>Revisiones</th><th>Última</th></tr></thead><tbody>
    ${res.clientes.map((c) => `<tr><td><a href="/clientes/${enc(c.id)}">${esc(c.nombre)}</a></td><td>${c.revisiones}</td><td>${esc(fecha(c.ultima))}</td></tr>`).join('')}
  </tbody></table></div>` : '<p class="muted">Sin coincidencias.</p>'}
  <h2>Dispositivos (${res.dispositivos.length})</h2>
  ${res.dispositivos.length ? `<div class="tabla"><table><thead><tr><th>Dispositivo</th><th>Identificador</th><th>Android</th><th>Revisiones</th><th>Última</th></tr></thead><tbody>
    ${res.dispositivos.map((d) => `<tr><td><a href="/dispositivos/${enc(d.id)}">${esc(d.nombre || `${d.fabricante} ${d.modelo}`)}</a></td><td>${esc(d.id)}</td><td>${esc(d.version_android)}</td><td>${d.revisiones}</td><td>${esc(fecha(d.ultima_vez))}</td></tr>`).join('')}
  </tbody></table></div>` : '<p class="muted">Sin coincidencias.</p>'}
  <h2>Revisiones por folio (${res.revisiones.length})</h2>
  ${tablaRevisiones(res.revisiones)}`;
  return pagina('Buscar', `<h1>Buscar</h1>${formularioBusqueda(q)}${cuerpo}`, sesion);
}

function cliente(c, sesion) {
  return pagina(c.nombre, `
  <h1>${esc(c.nombre)}</h1>
  <p class="sub">Cliente · ${c.revisiones.length} revisiones</p>
  <dl class="datos tarjeta">
    <dt>Correo</dt><dd>${c.correo ? `<a href="mailto:${esc(c.correo)}">${esc(c.correo)}</a>` : '—'}</dd>
    <dt>Número</dt><dd>${c.telefono ? `<a href="tel:${esc(c.telefono.replace(/[^0-9+]/g, ''))}">${esc(c.telefono)}</a>` : '—'}</dd>
  </dl>
  <h2>Historial</h2>
  ${tablaRevisiones(c.revisiones, { cliente: false })}`, sesion);
}

function dispositivo(d, sesion, error) {
  const nombre = d.nombre || `${d.fabricante} ${d.modelo}`;
  return pagina(nombre, `
  <h1>${esc(nombre)}</h1>
  <p class="sub">${esc(d.fabricante)} ${esc(d.modelo)} · identificador ${esc(d.id)} · Android ${esc(d.version_android)} (API ${esc(d.nivel_api)})</p>
  <dl class="datos tarjeta">
    <dt>Primera revisión</dt><dd>${esc(fecha(d.primera_vez))}</dd>
    <dt>Última revisión</dt><dd>${esc(fecha(d.ultima_vez))}</dd>
  </dl>
  <h2>Historial de revisiones</h2>
  ${error ? `<div class="error">${esc(error)}</div>` : ''}
  <form method="get" action="/comparar">
    ${tablaRevisiones(d.revisiones, { dispositivo: false, comparar: d.revisiones.length > 1 })}
    ${d.revisiones.length > 1 ? '<p class="acciones"><button type="submit">Comparar las 2 seleccionadas</button></p>' : ''}
  </form>`, sesion);
}

/** Ficha técnica agrupada (mismo orden que en la app). */
function seccionFicha(ficha) {
  if (!ficha.length) return '';
  const grupos = agruparFicha(ficha).map(([g, datos]) => `
    <details class="grupo-ficha" open>
      <summary>${esc(g)} <span class="muted">(${datos.length})</span></summary>
      <dl class="datos">${datos.map((x) => `<dt>${esc(x.nombre)}</dt><dd>${esc(x.valor)}</dd>`).join('')}</dl>
    </details>`).join('');
  return `<h2>Ficha técnica del teléfono</h2>
  <p class="muted">Datos informados por Android al registrar la revisión.</p>
  <div class="tarjeta ficha">${grupos}</div>`;
}


function revision(r, sesion, mensaje) {
  const resultados = r.resultados.map((x) => `<tr>
    <td>${esc(x.nombre)}</td>
    <td>${chipResultado(x.resultado)}</td>
    <td><ul class="evidencia">${x.evidencia.map((e) => `<li>${esc(e)}</li>`).join('')}</ul>
      ${x.recomendacion ? `<div class="muted">Recomendación: ${esc(x.recomendacion)}</div>` : ''}</td>
  </tr>`).join('');
  const auditoria = r.auditoria.map((a) => `<tr>
    <td>${esc(fecha(a.fecha))}</td><td>${esc(a.accion)}</td><td>${esc(a.usuario ?? 'Aplicación Android')}</td>
    <td>${a.campo ? `<div class="muted">Antes: ${esc(a.anterior || '(vacío)')}</div><div>Después: ${esc(a.nuevo || '(vacío)')}</div>` : ''}</td>
  </tr>`).join('');
  const conteo = {};
  r.resultados.forEach((x) => { conteo[x.resultado] = (conteo[x.resultado] ?? 0) + 1; });
  const csrf = `<input type="hidden" name="csrf" value="${esc(sesion.csrf)}">`;
  return pagina(`Revisión ${r.folio}`, `
  <h1>Revisión ${esc(r.folio)}</h1>
  <p class="sub">${Object.entries(conteo).map(([k, n]) => `${chipResultado(k)} ${n}`).join(' ')}</p>
  ${mensaje ? `<div class="aviso">${esc(mensaje)}</div>` : ''}
  <p class="acciones">
    <a class="boton" href="/revisiones/${enc(r.id)}/pdf">Descargar reporte PDF</a>
    <a class="boton secundario" href="/dispositivos/${enc(r.dispositivo_id)}">Historial del dispositivo</a>
  </p>
  <div class="tarjeta"><dl class="datos">
    <dt>Cliente</dt><dd><a href="/clientes/${enc(r.cliente_id)}">${esc(r.cliente)}</a></dd>
    <dt>Correo del cliente</dt><dd>${r.cliente_correo ? `<a href="mailto:${esc(r.cliente_correo)}">${esc(r.cliente_correo)}</a>` : '—'}</dd>
    <dt>Número del cliente</dt><dd>${r.cliente_telefono ? `<a href="tel:${esc(r.cliente_telefono.replace(/[^0-9+]/g, ''))}">${esc(r.cliente_telefono)}</a>` : '—'}</dd>
    <dt>Técnico responsable</dt><dd>${esc(r.tecnico)}</dd>
    <dt>Fecha de la revisión</dt><dd>${esc(fechaHora(r.fecha))}</dd>
    <dt>Enviada desde el teléfono</dt><dd>${esc(fechaHora(r.enviada))}</dd>
    <dt>Recibida en el servidor</dt><dd>${esc(fechaHora(r.recibida))}</dd>
    <dt>Nombre del dispositivo</dt><dd><a href="/dispositivos/${enc(r.dispositivo_id)}">${esc(r.dispositivo_nombre || `${r.fabricante} ${r.modelo}`)}</a></dd>
    <dt>Marca</dt><dd>${esc(r.marca || r.fabricante)}</dd>
    <dt>Modelo</dt><dd>${esc(r.modelo)}</dd>
    <dt>Fabricante</dt><dd>${esc(r.fabricante)}</dd>
    <dt>Identificador</dt><dd>${esc(r.dispositivo_id)}</dd>
    <dt>Android</dt><dd>${esc(r.version_android)} (API ${esc(r.nivel_api)}) · app ${esc(r.version_app || '—')}</dd>
    <dt>Registro</dt><dd>${chipValidacion(r.estado_validacion)} · sincronizado desde Android</dd>
    <dt>Respuesta del cliente</dt><dd>${chipDecision(r.decision)}${r.decision_fecha ? ` <span class="muted">${esc(fecha(r.decision_fecha))} por ${esc(r.decision_por)}</span>` : ''}${r.decision_nota ? `<div>${esc(r.decision_nota)}</div>` : ''}</dd>
  </dl></div>
  ${r.advertencias.length ? `<div class="aviso"><b>Advertencias de validación</b><ul>${r.advertencias.map((a) => `<li>${esc(a)}</li>`).join('')}</ul></div>` : ''}

  <h2>Resultados (${r.resultados.length} pruebas realizadas)</h2>
  <p class="muted">Se muestran únicamente las pruebas incluidas en esta revisión, con la evidencia registrada en el teléfono.</p>
  <div class="tabla"><table><thead><tr><th>Prueba</th><th>Resultado</th><th>Evidencia</th></tr></thead><tbody>${resultados}</tbody></table></div>

  ${seccionFicha(r.ficha)}

  <h2>Observaciones</h2>
  <form class="tarjeta" method="post" action="/revisiones/${enc(r.id)}/observaciones">
    ${csrf}
    <textarea name="observaciones" maxlength="${MAX_OBSERVACIONES}" aria-label="Observaciones">${esc(r.observaciones)}</textarea>
    ${r.observaciones !== r.observaciones_origen ? `<p class="muted">Originales del técnico: ${esc(r.observaciones_origen || '(vacías)')}</p>` : ''}
    <p class="acciones"><button type="submit">Guardar observaciones</button><span class="muted">Cada cambio queda registrado en la trazabilidad.</span></p>
  </form>

  <h2>Respuesta del cliente</h2>
  <form class="tarjeta" method="post" action="/revisiones/${enc(r.id)}/decision">
    ${csrf}
    <p class="acciones">
      <select name="decision" aria-label="Decisión">
        ${Object.entries(DECISIONES).map(([k, v]) => `<option value="${k}"${k === r.decision ? ' selected' : ''}>${esc(v)}</option>`).join('')}
      </select>
      <input type="text" name="nota" maxlength="300" placeholder="Nota (opcional)" value="${esc(r.decision_nota)}" class="flexible">
      <button type="submit">Registrar respuesta</button>
    </p>
  </form>

  <h2>Trazabilidad</h2>
  <div class="tabla"><table><thead><tr><th>Fecha</th><th>Acción</th><th>Usuario</th><th>Cambio</th></tr></thead><tbody>${auditoria}</tbody></table></div>
  `, sesion);
}

/** Comparación de dos revisiones del mismo dispositivo (la más antigua a la izquierda). */
function comparacion(a, b, sesion) {
  const ids = [...new Set([...a.resultados.map((x) => x.prueba), ...b.resultados.map((x) => x.prueba)])];
  const porId = (r) => Object.fromEntries(r.resultados.map((x) => [x.prueba, x]));
  const pa = porId(a);
  const pb = porId(b);
  const celda = (x) => (x ? chipResultado(x.resultado) : '<span class="chip r-AUSENTE">No incluida</span>');
  const filas = ids.map((id) => {
    const x = pa[id];
    const y = pb[id];
    let cambio = '<span class="muted">—</span>';
    if (x && y) {
      const ra = RANGO[x.resultado];
      const rb = RANGO[y.resultado];
      if (ra == null || rb == null) cambio = x.resultado === y.resultado ? 'Sin cambio' : '<span class="muted">No comparable</span>';
      else if (rb > ra) cambio = '<span class="cambio-mejora">Mejoró</span>';
      else if (rb < ra) cambio = '<span class="cambio-empeora">Empeoró</span>';
      else cambio = 'Sin cambio';
    }
    return `<tr><td>${esc((x ?? y).nombre)}</td><td>${celda(x)}</td><td>${celda(y)}</td><td>${cambio}</td></tr>`;
  }).join('');
  const cab = (r) => `<a href="/revisiones/${enc(r.id)}">${esc(r.folio)}</a><div class="muted">${esc(fecha(r.fecha))}</div>`;
  return pagina('Comparar revisiones', `
  <h1>Comparar revisiones</h1>
  <p class="sub">${esc(a.dispositivo_nombre || `${a.fabricante} ${a.modelo}`)} · <a href="/dispositivos/${enc(a.dispositivo_id)}">historial</a></p>
  <p class="muted">«No incluida» significa que esa prueba no se ejecutó en la revisión: no se presupone ningún resultado.</p>
  <div class="tabla"><table><thead><tr><th>Prueba</th><th>${cab(a)}</th><th>${cab(b)}</th><th>Cambio</th></tr></thead><tbody>${filas}</tbody></table></div>`, sesion);
}

function registros(lista, filtros, sesion) {
  const opcion = (mapa, sel) => `<option value="">Todos</option>${Object.entries(mapa).map(([k, v]) => `<option value="${k}"${k === sel ? ' selected' : ''}>${esc(v)}</option>`).join('')}`;
  return pagina('Registros', `
  <h1>Estado de los registros</h1>
  <p class="sub">${lista.length} revisiones</p>
  <form class="linea" method="get" action="/registros">
    <label>Validación <select name="validacion">${opcion(ESTADOS_VALIDACION, filtros.validacion)}</select></label>
    <label>Respuesta del cliente <select name="decision">${opcion(DECISIONES, filtros.decision)}</select></label>
    <button type="submit">Filtrar</button>
  </form>
  <h2>Revisiones</h2>
  ${tablaRevisiones(lista)}`, sesion);
}

function error(codigo, mensaje, sesion) {
  return pagina(`Error ${codigo}`, `<h1>Error ${codigo}</h1><div class="error">${esc(mensaje)}</div><p><a href="/">Volver al panel</a></p>`, sesion);
}

module.exports = { login, panel, busqueda, cliente, dispositivo, revision, comparacion, registros, error, esc };
