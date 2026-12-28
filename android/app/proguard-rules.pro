# Sayfadaki düğmeler bu köprünün adlarını kullanır; küçültme adları değiştirmesin.
-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }
-keepattributes JavascriptInterface,SourceFile,LineNumberTable
