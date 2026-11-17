# SensorCheck

SensorCheck es un sistema para **diagnosticar los sensores de teléfonos Android** y **guardar el historial de revisiones técnicas** de un taller de reparación.

Tiene tres partes:

| Parte | Quién la usa | Para qué |
|---|---|---|
| **Aplicación móvil Android** | Técnico (y el dueño del teléfono) | Ver los sensores del teléfono, monitorear lecturas en tiempo real, ejecutar pruebas y registrar la revisión. Funciona **sin internet**. |
| **Servicios centrales (Supabase)** | — | Recibir, validar y guardar las revisiones en un historial central. |
| **Plataforma web** | Administrador | Consultar el historial, comparar revisiones, editar observaciones y generar reportes PDF. |

> **Estado del proyecto:** fase de análisis y diseño. Los requisitos y la arquitectura ya están documentados en [`docs/`](docs/README.md); la implementación todavía no ha comenzado.

---

## Funcionalidades principales

- Detectar los sensores del teléfono, verlos por categoría y consultar su información técnica.
- Monitorear en tiempo real los valores de un sensor.
- Ejecutar un diagnóstico completo o pruebas individuales, guiadas paso a paso.
- Clasificar cada resultado como **Respuesta correcta**, **Sin respuesta**, **Inconclusa** o **No ejecutada**, con su explicación y sus limitaciones.
- Registrar clientes, dispositivos y revisiones (con folio, técnico, fecha y observaciones).
- Guardar las revisiones en el teléfono y sincronizarlas con la nube cuando haya conexión, sin crear duplicados.
- Desde la web: buscar, filtrar, comparar revisiones, editar observaciones conservando el historial de cambios y generar reportes PDF.

La lista completa está en [docs/requisitos.md](docs/requisitos.md) y [docs/historias-de-usuario.md](docs/historias-de-usuario.md).

---

## Tecnologías

| Componente | Tecnología |
|---|---|
| App móvil | Kotlin, Android Studio, SensorManager, Room (SQLite), WorkManager, Retrofit |
| Servicios centrales | Supabase (PostgreSQL, autenticación, API REST) |
| Plataforma web | HTML, CSS y JavaScript |
| Comunicación | HTTPS con JSON |

---

## Estructura del repositorio

```
sensorcheck/
├── README.md              ← este archivo
├── CONTRIBUTING.md        ← reglas para colaborar (ramas, commits, merge requests)
└── docs/
    ├── README.md          ← índice de la documentación
    ├── arquitectura.md    ← resumen del Documento de Arquitectura (DAS) y modelo C4
    ├── requisitos.md      ← requisitos funcionales y no funcionales
    ├── historias-de-usuario.md
    ├── decisiones.md      ← decisiones técnicas del equipo
    ├── reuniones/         ← notas de reuniones
    └── entregables/       ← PDF y Excel originales entregados en la materia
```

Las carpetas del código (`app-movil/`, `web/`, etc.) se agregarán cuando empiece la implementación.

---

## Instalación y uso

> ⚠️ Esta sección se completará cuando exista código. Por ahora solo se indican los requisitos previstos.

**Requisitos previstos para desarrollar:**

- Android Studio (versión estable más reciente) con soporte para Kotlin.
- Un teléfono Android físico para probar los sensores (el emulador no tiene todos los sensores reales).
- Una cuenta de Supabase para los servicios centrales.
- Un navegador moderno (Chrome, Firefox, Edge) para la plataforma web.

**Clonar el repositorio:**

```bash
git clone <URL-del-repositorio-en-GitLab>
cd sensorcheck
```

---

## Equipo

**Instituto Tecnológico Superior de Atlixco** — Ingeniería en Sistemas Computacionales

| Integrante |
|---|
| Mayte Blas Copalcuatzin |
| Isaí Raziel Toledo Mariscal |
| Salvador Calyecatl Sánchez |
| Diego Martínez Tlatelpa |

---
