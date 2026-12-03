# Energy Gym — Sistema de Gestión Integral (`Grupo04_MW_Gym`)

Aplicación web para la gestión integral de **Energy Gym** (Sede Av. Las Américas, Ate — Lima), desarrollada con **Java 21** y **Spring Boot 4.1.1**.

---

## Stack Tecnológico

- **Backend:** Java 21, Spring Boot 4.1.1 (Web MVC, Data JPA, Validation, Security)
- **Autenticación y Seguridad:** Sesiones con protección CSRF en vistas web + API REST stateless con JWT (`jjwt 0.12.6`) y revocación por versión de token
- **Base de Datos:** PostgreSQL (Supabase) en desarrollo/producción · H2 en memoria para pruebas
- **Frontend:** Thymeleaf, Bootstrap 5.3, FontAwesome 6, JavaScript modular (ES6)

---

## Roles del Sistema (RBAC)

| Rol | Alcance principal |
| :--- | :--- |
| **`CLIENTE`** | Portal de socio: mi membresía, rutina semanal, carnet digital QR, congelamiento, reservas, tienda de suplementos, compras y Coach IA. |
| **`RECEPCION`** | Registro y edición de socios, asignación de membresías, cobros presenciales, entrega de pedidos, atención de reservas y registro de afluencia. |
| **`ADMINISTRACION`** | Dashboard de tendencias con filtro por día o rango inclusivo (hasta 366 días, hora de Lima), gráficos de ingresos, pagos y afluencia, exportación Excel del período y estado operativo actual; gestión de planes, promociones, inventario, equipos y mantenimientos. |
| **`GESTOR_TECNICO`** | Administración de cuentas internas, cambio de roles, revocación de accesos y auditoría (aislado de operaciones comerciales). |

---

## Funcionalidades Destacadas

- **Bloqueo temporal de acceso:** cinco intentos fallidos consecutivos por cuenta, compartidos entre `POST /login` y `POST /api/auth/login`, bloquean nuevos inicios de sesión durante cinco minutos. Un inicio correcto reinicia el contador; los intentos durante el bloqueo no lo prolongan. La API conserva su respuesta genérica `401` y el bloqueo no revoca sesiones ni tokens ya emitidos. El formulario tiene un contador por sesión para mostrar la misma secuencia de avisos a correos existentes e inexistentes: avisa con dos intentos restantes y deshabilita el formulario con una cuenta regresiva al quinto fallo. Un correo con formato inválido no consume un intento web.
- **Planes y beneficios dinámicos (`BeneficioPlan`):** tarifas en modalidades `MENSUAL`, `TRIMESTRAL (-10%)` y `ANUAL (-20%)` con catálogo de beneficios configurable desde `/admin/planes` y tabla comparadora dinámica en `/planes`.
- **Control de acceso QR + Afluencia:** emisión de QR único por servidor (`GET /cliente/api/carnet/qr`), validación con horario de sede (`Lun–Vie 06:00–23:00`, `Sáb 07:00–20:00`, `Dom 08:00–14:00`, zona `America/Lima`), *cooldown* de 60 minutos por socio e incremento atómico en `registros_afluencia` (tope 80).
- **Chatbot Freemium + Coach IA:**
  - **Visitantes / sin plan activo:** motor local con datos reales de BD (planes, promociones, horarios, afluencia, suplementos) sin costo de API.
  - **Socios con membresía `ACTIVA`:** Coach IA vía Gemini HTTP (`GEMINI_API_KEY`) con contexto del socio, pre-filtro anti-*off-topic*, límite diario configurable y *fallback* automático offline.

---

## Configuración y Ejecución Local

1. **Crear archivo de variables de entorno:**
   Copia `.env.example` como `.env` en la raíz del proyecto (junto a `pom.xml`). El archivo `.env` está ignorado en `.gitignore`.

   ```properties
   DB_URL=jdbc:postgresql://aws-1-sa-east-1.pooler.supabase.com:5432/postgres?sslmode=require
   DB_USERNAME=postgres.<tu_proyecto>
   DB_PASSWORD=<tu_password>
   JWT_SECRET=<clave_secreta_minimo_32_caracteres>
   ```

   *(Opcional: configura `GEMINI_API_KEY` para habilitar el Coach IA en vivo; sin ella funciona el fallback local sin errores).*

2. **Ejecutar la aplicación:**
   - Desde **IntelliJ IDEA:** ejecutar `Grupo04MwGymApplication` (Spring Boot carga `.env` automáticamente mediante `spring.config.import=optional:file:.env[.properties]`).
   - Desde **terminal (Windows):**
     ```powershell
     .\mvnw.cmd spring-boot:run
     ```

3. **Ejecutar pruebas automatizadas:**
   ```powershell
   .\mvnw.cmd test
   ```
   *(Las pruebas usan H2 en memoria configurado en `src/test/resources/application.properties` sin tocar Supabase).*

---

## Supabase y selección del correo

En tu `.env` local (al lado de `pom.xml`), conserva `DB_URL` (URL JDBC de PostgreSQL con `sslmode=require`), `DB_USERNAME`, `DB_PASSWORD` y `JWT_SECRET`. Para probar contra el esquema existente de Supabase y enviar correo real, selecciona:

```properties
JPA_DDL_AUTO=validate
spring.profiles.active=brevo
```

La conexión a Supabase usa la configuración general de `application.properties`. Con `JPA_DDL_AUTO=validate`, Hibernate valida el esquema sin actualizarlo. Aplica las migraciones pendientes antes de iniciar el proyecto y no subas credenciales a Git.

Si el envío con Brevo no está disponible, detén la aplicación, cambia solo `spring.profiles.active` a `spring.profiles.active=mailpit` e inicia la aplicación de nuevo. Debe haber un Mailpit **en la misma computadora**, escuchando en `127.0.0.1:1025` (SMTP) y `127.0.0.1:8025` (buzón web). Si debes iniciarlo en Windows, usa `mailpit.exe --smtp 127.0.0.1:1025 --listen 127.0.0.1:8025`, sin configurar reenvío. Conserva la misma base de datos y consulta los códigos en `http://127.0.0.1:8025`; no llegarán al destinatario real. No actives ambos perfiles de correo a la vez. Si IntelliJ, la terminal o los argumentos de arranque ya fijan `SPRING_PROFILES_ACTIVE`, `--spring.profiles.active` o `SPRING_MAIL_*`, quita esas configuraciones para que no reemplacen los valores del `.env` y de los perfiles. Arrancar la app no prueba la entrega de correo; solicita un código desde el portal.

## Perfil del cliente

En **Mi perfil**, el cliente puede consultar los datos de su cuenta, actualizar su teléfono de nueve dígitos desde **Editar datos** y acceder al cambio de contraseña. En **Facturación**, puede consultar el plan y el último pago registrado de una membresía (pago en recepción o compra en línea simulada). Para órdenes anteriores a V13 sin fecha de confirmación guardada, se muestra la fecha de la orden, identificada como tal. Las nuevas compras en línea de membresía muestran una terminación ficticia de cuatro dígitos (`4242`); los pagos sin terminación registrada no muestran números. El perfil no guarda tarjetas ni modifica pagos; **Mis compras** conserva su propio historial.

Administración, Recepción y Gestor Técnico también pueden cambiar su propia contraseña o configurar la verificación en dos pasos desde **Mi perfil → Seguridad**. La verificación requiere acceso al correo de la cuenta y que el servidor pueda enviar mensajes.

## Verificación en dos pasos

La opción está desactivada inicialmente. En **Mi perfil → Seguridad**, confirma la contraseña actual y un código enviado al correo de la cuenta para activar o desactivar la opción. El código vence en cinco minutos. Al confirmar el cambio, la sesión actual continúa y se revocan los accesos anteriores. Volver a **Mi perfil** o abrir de nuevo la configuración descarta el paso pendiente: debes confirmar de nuevo tu contraseña.

- Web: con la opción activa, el inicio de sesión solicita el código antes de abrir el portal.
- API: con la opción activa, `POST /api/auth/login` devuelve `202` con `status: VERIFICATION_REQUIRED` y `challengeId`, sin JWT. Envía `{"challengeId":"…","code":"…"}` a `POST /api/auth/login/confirmar` para recibir el JWT. Sin la opción activa se conserva la respuesta anterior.
- Cambio de contraseña: confirma tu contraseña actual, ingresa el código solo si la opción está activa y después elige una nueva contraseña. El medidor del registro y del cambio es orientativo y no reemplaza la validación del servidor.

## Verificación del correo en el registro

El registro público exige confirmar un código de seis dígitos antes de crear la cuenta, tanto para pago en línea simulado como para preinscripción en recepción. El código vence en cinco minutos y la confirmación solo habilita un registro con el mismo correo desde la sesión que la solicitó. Esta verificación no activa el segundo factor ni modifica el alta interna de socios. Requiere un proveedor SMTP configurado; con Mailpit o Mailtrap Sandbox, consulta el código en el buzón de prueba en lugar del correo real.

## Correo de prueba para verificación y cambio de contraseña

Para probar el flujo sin enviar correo real, inicia Mailpit en la interfaz local y selecciona `spring.profiles.active=mailpit` en tu `.env`, como se indica en **Supabase y selección del correo**. El perfil ya incluye el servidor, el puerto SMTP y el remitente de prueba.

Abre **Mi perfil → Seguridad → Activar verificación** con una cuenta local y consulta su código en el buzón de prueba (Mailpit: `http://127.0.0.1:8025`). Una vez activa, el inicio de sesión y el cambio de contraseña solicitan sus propios códigos. Salir del cambio con **Volver a Mi perfil** o comenzar un nuevo cambio requiere confirmar de nuevo la contraseña actual. Sin un remitente y SMTP configurados, no se emiten códigos.

## Correo real con Brevo (opcional)

Para el despliegue con correo real usa los perfiles `prod,brevo` y configura `BREVO_SMTP_LOGIN`, `BREVO_SMTP_KEY` (clave SMTP) y `BREVO_FROM` (remitente validado). Configura `APP_PASSWORD_RECOVERY_BASE_URL` con el origen público HTTPS del portal. Con `prod`, una URL vacía o local mantiene la aplicación disponible y desactiva el envío de recuperación hasta que se configure el origen público. Antes de la demo, verifica desde el despliegue que llegue un código de registro y que un enlace de recuperación abra el dominio correcto.

El perfil `brevo` usa `smtp-relay.brevo.com:587` con autenticación, STARTTLS obligatorio y verificación del certificado. Mantén Mailpit en desarrollo si no quieres enviar correos reales.

La selección del perfil va en el `.env`, como indica la sección **Supabase y selección del correo**. Puedes iniciar con el `main` de IntelliJ o con `.\mvnw.cmd spring-boot:run` desde la raíz. Si prefieres ingresar los datos de Brevo en PowerShell en lugar de guardarlos en el archivo local, usa:

```powershell
$env:BREVO_SMTP_LOGIN = Read-Host "Login SMTP de Brevo"
$env:BREVO_FROM = Read-Host "Correo del remitente verificado"
$env:BREVO_SMTP_KEY = [System.Net.NetworkCredential]::new('', (Read-Host "Clave SMTP de Brevo" -AsSecureString)).Password
try {
    .\mvnw.cmd spring-boot:run
} finally {
    Remove-Item Env:BREVO_SMTP_KEY -ErrorAction SilentlyContinue
}
```

El **login SMTP** no es el remitente. Usa la **clave SMTP**, no una clave de API. No compartas la clave por chat ni la subas a Git. El perfil solo configura el correo: no cambia la base a la que apunta la aplicación. Si usas el perfil `prod`, activa ambos perfiles (`prod,brevo`) y aplica antes las migraciones que falten.

Prueba con una cuenta de cliente asociada a un buzón que controles: en **Mi perfil → Seguridad**, solicita el código y comprueba que puedes confirmarlo antes de que caduque. Si estás usando Mailpit en otra instancia local, esa instancia no cambiará de proveedor.

## Recuperación de contraseña del portal

En **Iniciar sesión → ¿Olvidaste tu contraseña?**, el correo escrito se copia al formulario de recuperación sin colocarlo en la URL. Selecciona **Enviar enlace a este correo**. La confirmación no revela si existe una cuenta activa del portal ni si se envió el correo. El enlace vence en 5 minutos y solo puede utilizarse una vez. Si ya hay un enlace vigente, no se reemplaza ni se envía otro correo. Si no recibes el mensaje, revisa la carpeta de correo no deseado y vuelve a intentarlo después de 5 minutos. Guardar la nueva contraseña revoca sesiones y JWT anteriores sin desactivar la verificación en dos pasos.

- Solicitud: `GET /recuperar-contrasena`, `POST /recuperar-contrasena/correo` (precarga desde el inicio de sesión) y `POST /recuperar-contrasena` (solicitud). Confirmación: `GET /recuperar-contrasena/enviado`.
- Restablecimiento: `GET /restablecer-contrasena?token=…` redirige al formulario sin el token en la URL; `POST /restablecer-contrasena` guarda el cambio. Confirmación: `GET /restablecer-contrasena/confirmada`. Todos los POST requieren CSRF.
- Para una vista previa aislada, usa PostgreSQL local y el perfil `mailpit`. Revisa el enlace en `http://127.0.0.1:8025`. En desarrollo, si el origen está vacío, los enlaces usan `127.0.0.1` y el puerto de la aplicación (8080 por defecto). Puedes fijar otro origen con `app.password-recovery.base-url`. Los enlaces fuera de loopback requieren HTTPS.
- Se admite un enlace vigente por cuenta (controlado en PostgreSQL) y hasta diez solicitudes por dirección de red en 15 minutos, por instancia. Detrás de un proxy, la dirección efectiva debe venir de una configuración de proxy confiable.
- Aplica `V15__password_recovery.sql` antes de iniciar una instalación que valida el esquema. No registres parámetros de la URL de los enlaces de recuperación.

## Migraciones SQL

Los scripts en `src/main/resources/db/migration/` (`V2`–`V15`) documentan la evolución del esquema para entornos con `spring.jpa.hibernate.ddl-auto=validate` (perfil `prod`). En desarrollo (`ddl-auto=update`), Hibernate sincroniza el esquema automáticamente. Para conservar los valores por defecto en bases existentes, aplica `V11`–`V15` en PostgreSQL antes de iniciar con `prod`; no se ejecutan automáticamente.

---

## Creación de cuentas internas (`RECEPCION`, `ADMINISTRACION`, `GESTOR_TECNICO`)

El sistema separa la administración comercial (`ADMINISTRACION`) de la gestión de cuentas (`GESTOR_TECNICO`):

1. **Primer `GESTOR_TECNICO`:** define `TECNICO_INITIAL_USERNAME` y `TECNICO_INITIAL_PASSWORD` en tu `.env` (o variables de entorno del contenedor) antes de arrancar. Si no existe ningún `GESTOR_TECNICO` activo en la base de datos, `DataInitializerConfig` lo creará automáticamente al iniciar.
2. **Crear cuentas de `RECEPCION` y `ADMINISTRACION`:** inicia sesión en `/login` con el `GESTOR_TECNICO`. Ingresarás al panel **`/tecnico/cuentas`**, donde puedes crear manualmente usuarios con rol `RECEPCION`, `ADMINISTRACION` o `GESTOR_TECNICO`, cambiar sus roles o activarlos/desactivarlos con registro de auditoría.

---

## Despliegue con Docker (Puerto configurable)

El proyecto incluye un `Dockerfile` multi-etapa (Java 21) y `.dockerignore`. El puerto HTTP se controla con la variable `PORT` (`server.port=${PORT:8080}`), por lo que puedes levantarlo en **cualquier puerto distinto al `8080`**.

1. **Construir la imagen:**
   ```bash
   docker build -t energy-gym:latest .
   ```

2. **Ejecutar el contenedor en otro puerto (ejemplo: puerto `8090`):**
   ```bash
   docker run -d --name energy-gym \
     --env-file .env \
     -e PORT=8090 \
     -p 8090:8090 \
     energy-gym:latest
   ```
   *(También puedes dejar `PORT=8080` dentro del contenedor y mapear otro puerto en el host, por ejemplo `-p 3000:8080`, si tu servidor o Nginx/Caddy/Traefik ya apunta al puerto externo).*

3. **Variables recomendadas en producción (`--env-file .env`):**
   - `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` (PostgreSQL / Supabase)
   - `JWT_SECRET` (mínimo 32 caracteres)
   - `PORT=8090` (o el puerto asignado en el servidor)
   - `SPRING_PROFILES_ACTIVE=prod,brevo` (o solo `prod` si no usarás envío de correo)
   - `APP_PASSWORD_RECOVERY_BASE_URL=https://tudominio.com`
   - `TECNICO_INITIAL_USERNAME` y `TECNICO_INITIAL_PASSWORD` (para crear el primer Gestor Técnico si la BD está limpia)
