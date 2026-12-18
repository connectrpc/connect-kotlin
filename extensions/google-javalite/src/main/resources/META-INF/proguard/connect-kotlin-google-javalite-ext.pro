# Consumer rules for connect-kotlin-google-javalite-ext.
#
# protobuf-javalite looks up the static getDefaultInstance() method of a
# generated message class by name (Internal.getDefaultInstance) to create the
# parser used for responses and error details. Renaming or removing the method
# makes the first response fail with NoSuchMethodException.
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite {
    public static ** getDefaultInstance();
}
