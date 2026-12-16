package com.leo.tinyplayer.data.net;

import android.util.Log;

import com.leo.tinyplayer.data.port.TlsProvider;

import java.security.Provider;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;

// TlsProvider adapter: installs Conscrypt (bundled BoringSSL) as the default TLS
// stack so Android 7.1 can negotiate modern HTTPS without any LAN helper.
public final class ConscryptTls implements TlsProvider {
    private static boolean installed;

    @Override
    public void ensure() {
        if (installed) return;
        try {
            Provider p = org.conscrypt.Conscrypt.newProvider();
            SSLContext ctx = SSLContext.getInstance("TLS", p);
            ctx.init(null, null, null);
            HttpsURLConnection.setDefaultSSLSocketFactory(ctx.getSocketFactory());
            installed = true;
            Log.e("TP", "Conscrypt TLS ready: " + p.getName());
        } catch (Throwable t) {
            Log.e("TP", "Conscrypt init FAILED", t);
        }
    }
}
