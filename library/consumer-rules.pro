# Carpetas de red (D-135). Estas librerías crean clases por nombre (reflexión); R8 no lo ve y las borraría.

# SFTP (JSch): cifrados, intercambio de claves y firmas se eligen por nombre desde su configuración.
-keep class com.jcraft.jsch.** { *; }

# SMB (smbj): mensajes y su bus de eventos (mbassador busca los manejadores por anotaciones).
-keep class com.hierynomus.** { *; }
-keep class net.engio.mbassy.** { *; }

# FTP (Apache Commons Net): los lectores de listados se pueden elegir por nombre.
-keep class org.apache.commons.net.ftp.parser.** { *; }

# Partes opcionales que estas librerías no usan en Android.
-dontwarn org.slf4j.**
-dontwarn org.bouncycastle.**
-dontwarn javax.el.**
-dontwarn org.ietf.jgss.**
-dontwarn com.sun.jna.**
-dontwarn org.newsclub.net.unix.**
-dontwarn org.apache.logging.log4j.**
-dontwarn java.lang.management.**
-dontwarn javax.naming.**
