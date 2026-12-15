# El motor nativo busca estas clases y métodos por nombre (JNI).
-keep class app.nimbeat.engine.NativeEngine { native <methods>; }
-keep class app.nimbeat.engine.MqaCheck { native <methods>; }
