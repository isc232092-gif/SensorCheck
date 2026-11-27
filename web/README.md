# SensorCheck — servicio central y plataforma web

Recibe las revisiones que envía la app Android, las valida, las guarda en una base de datos central
y permite a los administradores consultarlas, compararlas, anotarlas y exportarlas en PDF.

```
App Android ──PUT /api/v1/revisiones/{id}──▶ Servicio (Node.js) ──▶ SQLite ──▶ Plataforma web
 (guarda sin conexión,                         valida (RF-13)            (RF-14)    (RF-16, RF-20, RF-22)
  reintenta con WorkManager)
```

## Por qué esta tecnología

- **Sin dependencias ni servicios de pago.** Solo Node.js ≥ 22.13 (usa `node:sqlite`, `node:http` y
  `node:crypto`, incluidos en Node). No hay `npm install`, ni claves de terceros, ni datos fuera de tu servidor.
- **Portátil.** Funciona en un PC de la red local, en un VPS o en cualquier hospedaje que ejecute Node.
  Para publicarlo en Internet colócalo detrás de HTTPS (por ejemplo Caddy o Nginx) y define
  `SENSORCHECK_COOKIE_SEGURA=1`.
- **Contrato estable.** Si más adelante se migra a otra nube, la app solo depende de
  `PUT /api/v1/revisiones/{id}` con el JSON de `test/fixtures/revision-android.json`.

## Iniciar

```bash
cd web
# 1. Crear el administrador (pide la contraseña, mínimo 10 caracteres)
npm run crear-admin -- admin@tu-dominio.com "Nombre del administrador"

# 2. Arrancar con una clave para los teléfonos (mínimo 16 caracteres)
#    PowerShell:
$env:SENSORCHECK_CLAVES_DISPOSITIVO="una-clave-larga-y-secreta"; npm start
#    Bash:
SENSORCHECK_CLAVES_DISPOSITIVO="una-clave-larga-y-secreta" npm start
```

Abre <http://localhost:8080> e inicia sesión.

| Variable | Valor por defecto | Uso |
|---|---|---|
| `PUERTO` | `8080` | Puerto HTTP |
| `SENSORCHECK_DB` | `web/datos/sensorcheck.db` | Archivo de la base de datos |
| `SENSORCHECK_CLAVES_DISPOSITIVO` | — (obligatoria) | Claves aceptadas de los teléfonos, separadas por comas |
| `SENSORCHECK_COOKIE_SEGURA` | `0` | `1` si se sirve por HTTPS |

## Conectar la app Android

En la app: **Diagnóstico → Revisiones registradas → Configurar servidor**.

- Dirección: `http://IP-DEL-PC:8080` (desde el emulador: `http://10.0.2.2:8080`).
- Clave del dispositivo: la misma de `SENSORCHECK_CLAVES_DISPOSITIVO`.

La versión *debug* de la app permite HTTP en la red local; la versión *release* exige HTTPS.

## Funciones

- Inicio de sesión con correo y contraseña (scrypt, sesiones de 8 h, bloqueo tras 10 intentos fallidos, CSRF).
- Búsqueda de clientes (sin distinguir acentos), dispositivos (modelo, fabricante, id) y folios.
- Historial por cliente y por dispositivo.
- Detalle de cada revisión con **solo** las pruebas recibidas y su evidencia.
- Comparación de dos revisiones del mismo dispositivo («No incluida» cuando una prueba no se ejecutó).
- Edición de observaciones con trazabilidad (valor anterior, nuevo, usuario y fecha); se conservan las originales.
- Registro de aceptación o rechazo del cliente.
- Reporte PDF por revisión.
- Estado de los registros (validación y respuesta del cliente) con filtros.

## API

`PUT /api/v1/revisiones/{id}` con cabecera `X-Clave-Dispositivo`.

| Respuesta | Significado | La app… |
|---|---|---|
| `201` | Registrada | la marca *Sincronizada* |
| `200` | Ya existía con el mismo contenido (reenvío) | la marca *Sincronizada*, sin duplicar |
| `422` | Datos no válidos (`errores`) | la marca *Rechazada* con el motivo |
| `409` | Folio usado por otra revisión, o id con contenido distinto | la marca *Rechazada* |
| `401` | Clave incorrecta | la deja *Pendiente* y reintenta |

## Pruebas

```bash
npm test
```

Cubren validación, idempotencia, autenticación, CSRF, consulta, comparación, trazabilidad,
escape de HTML y estructura del PDF. El archivo `test/fixtures/revision-android.json` también lo
verifican las pruebas de la app (`ContratoServidorTest`), así que ambos lados no pueden divergir.

## Copias de seguridad

La base de datos es un único archivo SQLite (`datos/sensorcheck.db`). Cópialo con el servicio detenido,
o usa `sqlite3 sensorcheck.db ".backup copia.db"`. No lo subas a repositorios: contiene datos de clientes.
