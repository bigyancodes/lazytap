# LazyTap release build rules (R8).
# Everything LazyTap needs is referenced from code or the manifest, so R8 keeps it on its own.
# Keep line numbers so crash reports in Play Console point at the right place.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
