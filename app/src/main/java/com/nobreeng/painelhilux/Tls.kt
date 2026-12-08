package com.nobreeng.painelhilux

import android.content.Context
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory

/**
 * Multimídias com Android antigo costumam não ter as raízes ISRG Root X1/X2 (Let's Encrypt),
 * e as rotas falham com SSLHandshakeException. Aqui somamos essas duas raízes às do sistema;
 * a verificação do certificado e do nome do site continua ligada.
 */
object Tls {
    @Volatile var f12: javax.net.ssl.SSLSocketFactory? = null
    fun install(ctx: Context) {
        try {
            val cf = CertificateFactory.getInstance("X.509")
            val ks = KeyStore.getInstance(KeyStore.getDefaultType())
            ks.load(null, null)
            try {
                val sys = KeyStore.getInstance("AndroidCAStore")
                sys.load(null)
                var i = 0
                val en = sys.aliases()
                while (en.hasMoreElements()) {
                    val c = sys.getCertificate(en.nextElement())
                    if (c != null) ks.setCertificateEntry("sys" + i++, c)
                }
            } catch (e: Exception) { }
            for (id in intArrayOf(R.raw.isrg_x1, R.raw.isrg_x2)) {
                ctx.resources.openRawResource(id).use { ks.setCertificateEntry("isrg" + id, cf.generateCertificate(it)) }
            }
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            tmf.init(ks)
            val sc = SSLContext.getInstance("TLS")
            sc.init(null, tmf.trustManagers, null)
            HttpsURLConnection.setDefaultSSLSocketFactory(sc.socketFactory)
            try { val s12 = SSLContext.getInstance("TLSv1.2"); s12.init(null, tmf.trustManagers, null); f12 = s12.socketFactory } catch (e: Exception) { }
        } catch (e: Exception) { }
    }
}
