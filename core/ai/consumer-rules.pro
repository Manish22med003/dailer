# LiteRT-LM ships no keep rules; its native code looks up these classes and members by name (JNI).
-keep class com.google.ai.edge.litertlm.** { *; }
# Its native code calls back into these by name; never rename or strip them (incl. R8-synthesized lambdas).
-keep interface com.google.ai.edge.litertlm.** { *; }
-keepclassmembers class * implements com.google.ai.edge.litertlm.LiteRtLmJni$JniMessageCallback { *; }
-keepclassmembers class * implements com.google.ai.edge.litertlm.MessageCallback { *; }
# ONNX Runtime looks up its Java classes from native code (JNI).
-keep class ai.onnxruntime.** { *; }
