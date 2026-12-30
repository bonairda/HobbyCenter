# Guía de administración

Para quien administra HobbyCenter desde el panel (`/admin`). Cada persona ve solo las áreas y pantallas que le permiten sus permisos. Las decisiones de diseño están en los ADR-086 a ADR-091 del [registro de decisiones](../08-registro-decisiones.md).

## Moverse por el panel

- **Menú por áreas** a la izquierda:
  - Resumen;
  - Catálogo;
  - Comunidad;
  - Personas;
  - Comunicación;
  - Contenido editorial;
  - Configuración;
  - Sistema.

  En el móvil, el menú se abre con **Secciones**.
- **Migas de pan** arriba: dicen en qué área y pantalla estás.
- **Buscar en el panel** (`Ctrl+K`, o `⌘K` en Mac):
  - escribe el nombre de una pantalla («auditoría», «roles»…);
  - o, con dos letras o más, una persona (usuario o email), un item, una tienda o una comunidad;
  - flechas para moverte, Enter para abrir y Esc para cerrar.
- Los filtros, el orden y la página de las tablas están en la dirección (URL): puedes guardarla o compartirla y volver atrás sin perderlos.

## Resumen: qué hay que hacer hoy

- **Por hacer**: cada cola con algo pendiente, la más antigua primero, con desde cuándo espera y el botón **Atender**, que abre la cola ya filtrada:
  - propuestas de items;
  - reportes de personas;
  - revisión preventiva del antispam;
  - disputas del mercado;
  - tiendas por verificar;
  - items incompletos.
- **Seguridad**: accesos fallidos, sesiones reutilizadas y cuentas suspendidas. En rojo si hay algo.
- **Estado del sistema**:
  - avisos que no se pudieron entregar en las últimas 24 h;
  - avisos atascados en la cola (más de 15 minutos sin salir);
  - importaciones fallidas en 7 días;
  - presupuesto de IA gastado este mes (en rojo a partir del 80 %).
- **Tendencias de 30 días**, con la variación frente a los 30 anteriores:
  - cuentas nuevas;
  - items publicados;
  - mensajes en foros;
  - actividad;
  - anuncios del mercado;
  - suscripciones de pago.

## Tablas y acciones en bloque

Las tablas de **Personas** y **Catálogo** se usan igual:

- **Ordenar**: pulsa la cabecera de una columna.
- **Columnas**: elige cuáles ver. Se recuerdan en tu navegador.
- **Exportar CSV**: descarga lo que está filtrado, como mucho 5000 filas. Se abre bien en Excel.
- **Acciones en bloque**:
  - marca filas (o «Marcar todos los de esta página») y elige la acción;
  - siempre se pide confirmación;
  - cada fila se trata por separado: si alguna no se puede (p. ej. un item ya publicado), el resto sí se hace y el aviso dice cuántas fallaron y por qué;
  - cada cambio queda en la auditoría.

Qué acciones hay en cada sitio:

| Dónde | Acciones |
|---|---|
| Catálogo | Publicar, rechazar (propuestas, con motivo) y retirar del catálogo (con motivo) |
| Personas | Suspender (cierra sus sesiones) y reactivar |
| Reportes | Resolver, resolver y retirar el contenido, y descartar |

## Personas

- **Ficha de cada persona** (pulsa su fila o búscala con `Ctrl+K`):
  - lo que ha hecho (colección, propuestas, foros, reseñas, mercado, tiendas, reportes);
  - sus **sesiones abiertas** (dispositivo, IP y último uso). Puedes cerrar una o todas, y tendrá que volver a entrar;
  - **notas internas**, que solo ve el equipo;
  - su historial reciente en la auditoría.
- **Cuenta y funciones**: estado, roles, suscripción (dar Premium a mano) y funciones concedidas.
- **Ver como esta persona** (solo superadministración), para entender lo que le pasa:
  - pide un motivo; la persona lo recibe en un aviso y queda en la auditoría;
  - es **solo lectura**: no se puede publicar, comprar, cambiar datos ni nada parecido;
  - dura 30 minutos como mucho. Una franja arriba dice a quién estás viendo y cuánto queda; **Salir** te devuelve a tu cuenta;
  - no se puede usar con cuentas del equipo.
- **Roles y permisos**:
  - los cuatro roles del sistema (usuario, moderación, administración, superadministración) no se cambian;
  - quien tiene `admin.role.manage` puede crear roles propios con los permisos que necesite (p. ej. «Soporte» con ver personas y la auditoría);
  - nadie puede dar un rol con permisos que no tiene;
  - los cambios en un rol llegan a cada persona en unos 15 minutos.

## Comunicación

- **Anuncios**: el aviso que sale arriba en toda la app.
  - texto en español e inglés;
  - nivel: información o aviso importante, que sale en rojo;
  - para quién: todas las personas, con sesión, Premium o equipos de tienda;
  - desde cuándo y hasta cuándo (vacío = hasta que lo borres);
  - cada persona puede cerrarlo.
- **Envíos a grupos**: un mensaje del equipo a un grupo de personas.
  1. **Nuevo envío**: asunto y mensaje en los dos idiomas, y un enlace opcional dentro de la app (p. ej. `/changelog`).
  2. **Canales**: la bandeja siempre; push y email si los marcas.
     - El email **solo** llega a quien ha aceptado «Novedades y anuncios de HobbyCenter» en sus ajustes de notificaciones.
     - Cada correo lleva baja en un clic.
  3. **Para quién**: añade segmentos, que se combinan (cuentas nuevas, sin actividad en 30 días, idioma, quien sigue un hobby, Premium, equipos de tienda). Sin segmentos va a todas las personas. Debajo ves cuántas lo recibirán y cuántas por email.
  4. **Guardar borrador** y **Enviarme una prueba** para ver cómo llega.
  5. **Enviar ahora** o **Programar**. Antes te dice a cuántas personas va. Un envío programado se puede cancelar hasta que sale.
  6. Al terminar, la lista muestra a cuántas personas llegó y cuántas entregas se hicieron, fallaron o están pendientes.
- **Notificaciones**: textos de los avisos por email y push, y qué canales están activos.

## Configuración

- **Ajustes del sistema**: cada ajuste tiene su formulario (interruptor, número con sus límites, lista de dominios, una cifra por tipo de contenido) y se valida al guardar.
  - Debajo de cada uno: quién lo cambió por última vez y **Historial**, con **Volver a este valor**.
  - Antispam: días que una cuenta se considera nueva, primeras aportaciones que se revisan, límites por hora de las cuentas nuevas, dominios bloqueados y dominios sospechosos.
- Hobbies, navegación, widgets, IA y pagos siguen como antes, ahora dentro del área Configuración.
- Los hobbies, sus módulos, su menú y el menú general se colocan arrastrando cada fila por los puntos de la izquierda. Mover un módulo mueve todas sus secciones en el menú de ese hobby.

## Sistema

- **Auditoría**: todo lo sensible queda registrado, filtrable por acción, persona, IP y fechas, y se puede exportar:
  - accesos;
  - cambios de cuentas y roles;
  - acciones en bloque;
  - «ver como»;
  - ajustes;
  - anuncios y envíos.

## Verificación en dos pasos (Fase 24)

- Todo el equipo (quien tiene acceso al panel) y los equipos de tienda **necesitan la verificación en dos pasos**. La primera vez que entres en el panel sin ella, te llevará a Ajustes → Seguridad para activarla con una app de códigos. Guarda los 10 códigos de recuperación.
- Si alguien pierde el móvil y sus códigos: en su ficha (Personas → la persona → Seguridad), «Quitar la verificación». Hazlo solo después de comprobar que es ella. Queda en su actividad de seguridad y en la auditoría, y podrá activarla de nuevo.
- En el resumen, «Equipo sin verificación en dos pasos» cuenta quién aún no la tiene (no puede usar el panel).
- Cuando abres la ficha de una persona, en su actividad de seguridad verá «El equipo de HobbyCenter consultó tu cuenta» (sin tu nombre).
