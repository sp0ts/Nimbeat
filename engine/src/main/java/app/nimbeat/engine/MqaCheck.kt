package app.nimbeat.engine

/**
 * Revisa si un archivo es MQA sin reproducirlo (D-145): decodifica hasta [seconds] con sonido y para al encontrar
 * la firma. No usa el motor de reproducción: se puede llamar desde varios hilos a la vez.
 */
object MqaCheck {
    init { System.loadLibrary("nimbeat_engine") }

    /** El JSON del análisis (campos mqa, mqaRate, mqaStudio) o {"error":…}. El fd sigue siendo de quien llama. */
    fun analyze(fd: Int, seconds: Double = 10.0): String = nativeAnalyzeMqa(fd, seconds)

    @JvmStatic private external fun nativeAnalyzeMqa(fd: Int, seconds: Double): String
}
