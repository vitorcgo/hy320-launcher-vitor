package dev.hy320.launcher

import android.util.Log
import java.lang.reflect.Method

/**
 * Ajustes de imagem do projetor: brilho, contraste, saturação, matiz e
 * temperatura de cor. Não precisa de root.
 *
 * Eles ficam no serviço de vídeo da Allwinner, e não em propriedades. A
 * interface e os números das chamadas foram descobertos pelo projeto ReHY320
 * (github.com/raffaeledf9/ReHY320, licença MIT) no app de ajustes do
 * fabricante:
 *
 *   serviço  vendor.aw.homlet.tvsystem.tvserver@1.0::ITvServer, instância "default"
 *   ler      chamada 98: recebe o identificador e devolve o valor
 *   gravar   chamada 97: recebe o identificador e o valor
 *
 * HwBinder e HwParcel não fazem parte do Android público, por isso tudo passa
 * por reflexão. Se o serviço não existir neste firmware, [available] é false e
 * a tela de ajustes avisa em vez de falhar.
 */
object Picture {

    const val BRIGHTNESS = 1
    const val SATURATION = 2
    const val CONTRAST = 3
    const val HUE = 4
    const val COLOUR_TEMPERATURE = 12

    /** Valor de fábrica de brilho, contraste, saturação e matiz. */
    const val DEFAULT_LEVEL = 50
    const val DEFAULT_TEMPERATURE = 0

    /**
     * Maior modo de temperatura de cor que funciona. O serviço aceita qualquer
     * número, mas no teste do ReHY320 só 0, 1 e 2 mudam a cor; 3 ou mais
     * apagam a imagem.
     */
    const val MOST_TEMPERATURE = 2

    private const val TAG = "HY320Imagem"
    private const val IFACE = "vendor.aw.homlet.tvsystem.tvserver@1.0::ITvServer"
    private const val GET = 98
    private const val SET = 97

    private var service: Any? = null
    private lateinit var newParcel: java.lang.reflect.Constructor<*>
    private lateinit var transact: Method
    private lateinit var writeToken: Method
    private lateinit var writeInt: Method
    private lateinit var verify: Method
    private lateinit var readInt: Method
    private lateinit var release: Method
    private var unavailable = false

    val available: Boolean
        @Synchronized get() = connect()

    @Synchronized
    private fun connect(): Boolean {
        if (service != null) return true
        if (unavailable) return false
        return try {
            val hwBinder = Class.forName("android.os.HwBinder")
            val parcel = Class.forName("android.os.HwParcel")
            val binderInterface = Class.forName("android.os.IHwBinder")
            val found = hwBinder.getMethod("getService", String::class.java, String::class.java)
                .invoke(null, IFACE, "default")
            if (found == null) {
                unavailable = true
                false
            } else {
                transact = binderInterface.getMethod("transact", Int::class.java, parcel, parcel, Int::class.java)
                writeToken = parcel.getMethod("writeInterfaceToken", String::class.java)
                writeInt = parcel.getMethod("writeInt32", Int::class.java)
                verify = parcel.getMethod("verifySuccess")
                readInt = parcel.getMethod("readInt32")
                release = parcel.getMethod("release")
                // Testa já aqui: se o firmware bloquear o HwParcel, o menu só avisa
                newParcel = parcel.getDeclaredConstructor()
                release.invoke(newParcel.newInstance())
                service = found
                true
            }
        } catch (t: Throwable) {
            Log.i(TAG, "Serviço de imagem indisponível neste firmware: $t")
            unavailable = true
            false
        }
    }

    /** Lê um valor, ou [fallback] se o serviço não responder. */
    @Synchronized
    fun get(id: Int, fallback: Int): Int {
        if (!connect()) return fallback
        val request = newParcel.newInstance()
        val reply = newParcel.newInstance()
        return try {
            writeToken.invoke(request, IFACE)
            writeInt.invoke(request, id)
            transact.invoke(service, GET, request, reply, 0)
            verify.invoke(reply)
            readInt.invoke(reply) as Int
        } catch (t: Throwable) {
            fallback
        } finally {
            free(reply)
            free(request)
        }
    }

    /** Grava um valor; false se o serviço recusou ou não existe. */
    @Synchronized
    fun set(id: Int, value: Int): Boolean {
        if (!connect()) return false
        val request = newParcel.newInstance()
        val reply = newParcel.newInstance()
        return try {
            writeToken.invoke(request, IFACE)
            writeInt.invoke(request, id)
            writeInt.invoke(request, value)
            transact.invoke(service, SET, request, reply, 0)
            verify.invoke(reply)
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Falha ao gravar $id=$value: $t")
            false
        } finally {
            free(reply)
            free(request)
        }
    }

    private fun free(parcel: Any) {
        try {
            release.invoke(parcel)
        } catch (_: Throwable) {
            // nada útil a fazer na limpeza
        }
    }
}
