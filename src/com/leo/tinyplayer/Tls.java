package com.leo.tinyplayer;

import android.util.Log;

import java.security.Provider;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;

// Installs Conscrypt (bundled BoringSSL) as the default TLS stack so this
// Android 7.1 device can negotiate modern HTTPS without any LAN helper.
public class Tls {
    static boolean done;

    public static synchronized void init() {
        if (done) return;
        try {
            Provider p = org.conscrypt.Conscrypt.newProvider();
            SSLContext ctx = SSLContext.getInstance("TLS", p);
            ctx.init(null, null, null);
            HttpsURLConnection.setDefaultSSLSocketFactory(ctx.getSocketFactory());
            done = true;
            Log.e("TP", "Conscrypt TLS ready: " + p.getName());
        } catch (Throwable t) {
            Log.e("TP", "Conscrypt init FAILED", t);
        }
    }
}
