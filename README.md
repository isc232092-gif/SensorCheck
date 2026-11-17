# SensorCheck

SensorCheck es un sistema para **diagnosticar los sensores de teléfonos Android** y **guardar el historial de revisiones técnicas** de un taller de reparación.

Tiene tres partes:

| Parte | Quién la usa | Para qué |
|---|---|---|
| **Aplicación móvil Android** | Técnico (y el dueño del teléfono) | Ver los sensores del teléfono, monitorear lecturas en tiempo real, ejecutar pruebas y registrar la revisión. Funciona **sin internet**. |
| **Servicios centrales (Supabase)** | — | Recibir, validar y guardar las revisiones en un historial central. |
| **Plataforma web** | Administrador | Consultar el historial, comparar revisiones, editar observaciones y generar reportes PDF. |

> **Estado del proyecto:** en desarrollo. Los requisitos y la arquitectura están documentados en [`docs/`](docs/README.md). La app móvil ya tiene sus primeros módulos (Sensores y Diagnóstico).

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
SensorCheck/
├── app/                   ← código de la aplicación móvil Android (Kotlin)
├── gradle/                ← configuración de Gradle
├── build.gradle.kts       ← configuración de compilación del proyecto
├── settings.gradle.kts
├── gradle.properties
├── gradlew / gradlew.bat  ← scripts para compilar sin instalar Gradle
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

La plataforma web se agregará más adelante.

---

## Instalación y uso

**Requisitos para desarrollar:**

- Android Studio (versión estable más reciente) con soporte para Kotlin.
- Un teléfono Android físico para probar los sensores (el emulador no tiene todos los sensores reales).
- Una cuenta de Supabase para los servicios centrales.
- Un navegador moderno (Chrome, Firefox, Edge) para la plataforma web.

**Clonar el repositorio:**

```bash
git clone <URL-del-repositorio-en-GitLab>
cd SensorCheck
```

**Abrir y ejecutar la app:**

1. En Android Studio elige **File → Open** y selecciona la carpeta `SensorCheck`.
2. Espera a que Gradle termine de sincronizar.
3. Conecta un teléfono Android con la *depuración USB* activada.
4. Pulsa **Run ▶** y elige tu teléfono.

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
