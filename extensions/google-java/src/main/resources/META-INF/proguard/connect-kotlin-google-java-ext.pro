# Consumer rules for connect-kotlin-google-java-ext.
#
# protobuf-java looks up the static getDefaultInstance() method of a generated
# message class by name (Internal.getDefaultInstance) to create the parser used
# for responses and error details. Renaming or removing the method makes the
# first response fail with NoSuchMethodException.
-keepclassmembers class * implements com.google.protobuf.MessageLite {
    public static ** getDefaultInstance();
}
