# Componente de conexión móvil

`build_haslo.ps1` descarga cloudflared 2026.12.0 desde la publicación oficial de Cloudflare y valida su SHA-256 antes de incluirlo en el paquete del escritorio. El usuario no tiene que instalar Node.js ni abrir una consola para conectarse.

El ejecutable externo se distribuye dentro de la carpeta de Haslo y se inicia sin ventana, bajo control del backend. No se versiona el binario en Git. Cloudflared está licenciado bajo Apache 2.0: https://github.com/cloudflare/cloudflared/blob/master/LICENSE

El túnel temporal usa HTTPS, no requiere cuenta y termina al desconectar o apagar Haslo. El enlace cambia al crear otro túnel; la PC debe permanecer encendida. Los Quick Tunnels son para pruebas/desarrollo y no tienen garantía de disponibilidad: https://developers.cloudflare.com/tunnel/get-started/quick-tunnels/
