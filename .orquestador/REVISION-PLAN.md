# Revisión independiente GPT · Ajustar antes de ejecutar

Cambios propuestos para aprobación junto con el plan.

1. Validar exactamente esquema, dominio, puerto y ruta de retorno PKCE. Probar URI manipulada, credenciales incompletas y qué pares recibe el APK sin revelar valores. Revisar TidalSettings.kt línea 266 y TidalApi.kt línea 106.
2. Simular respuestas 429 y 500 para un álbum ya sincronizado. Aplazar las bajas hasta una lectura completa y propagar la cancelación en Tidal.kt líneas 323–331.
3. En Library.kt líneas 309–348, hacer que el trabajador espere al escaneo y reciba su resultado. Cancelar trabajos pendientes y activos antes de eliminar una fuente y comprobar que una ejecución tardía no restaure sus datos.

La reutilización propuesta es adecuada. Falta verificar el APK y reproducir el corte en el dispositivo afectado.
