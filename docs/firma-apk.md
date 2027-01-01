# Firma fija de los APK (D-350)

Android solo instala un APK encima de otro si los dos tienen la misma firma. Con la firma fija, cada versión nueva se instala encima y conserva tus datos.

## Agregar los secretos en GitHub (una sola vez)

Necesitas el archivo `nimbeat-firma-secretos.txt`, que trae los dos valores. Sirve desde el teléfono o el PC.

1. Abre [Settings › Secrets and variables › Actions](https://github.com/sp0ts/Nimbeat/settings/secrets/actions) del repositorio.
2. Toca **New repository secret**. En *Name* escribe `NIMBEAT_KEYSTORE_PASSWORD`, en *Secret* pega la clave y toca **Add secret**.
3. Repite con `NIMBEAT_KEYSTORE_BASE64` y el texto largo, entero.

La próxima compilación ya sale con la firma fija. Si un valor quedó mal pegado, se detiene en el primer minuto, en el paso **Preparar la firma**, y dice cuál es.

## La última desinstalación

El APK que ya tienes lleva una firma vieja: hay que desinstalarlo una vez más. Después, todo se instala encima. Se puede instalar una versión igual o más nueva, no una con un número de versión menor.

## Guardar la clave

- Guarda `nimbeat-firma.p12` y `nimbeat-firma-secretos.txt` en un lugar privado, como un gestor de contraseñas. GitHub no deja volver a ver los secretos.
- No los subas al repositorio ni los compartas: quien los tenga puede firmar un APK que se instale encima de tu Nimbeat.
- Si se pierden, se crea otra firma, se cambia la huella de `.github/firma-sha256.txt` y hay que desinstalar una vez más.

## Compilar en el PC con la misma firma (opcional)

En `local.properties`, que no se sube al repositorio:

```properties
nimbeat.keystore.file=/ruta/a/nimbeat-firma.p12
nimbeat.keystore.password=la clave
```
