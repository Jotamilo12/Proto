package com.jotam.protocolo100;

import java.net.URI;

/** Ruta del documento empaquetado, resuelta por la app sin consultar DNS ni red. */
final class LocalPage {
    static final String URL = "https://protocolo100.invalid/";

    private LocalPage() {}

    static boolean accepts(String url) {
        try {
            URI uri = new URI(url);
            String path = uri.getRawPath();
            return "https".equalsIgnoreCase(uri.getScheme())
                    && "protocolo100.invalid".equalsIgnoreCase(uri.getHost())
                    && uri.getRawUserInfo() == null && uri.getRawQuery() == null
                    && (uri.getPort() == -1 || uri.getPort() == 443)
                    && (path == null || path.isEmpty() || "/".equals(path) || "/index.html".equals(path));
        } catch (Exception invalid) { return false; }
    }
}
