# LiteRT-LM ships no keep rules; its native code looks up these classes and members by name (JNI).
-keep class com.google.ai.edge.litertlm.** { *; }
