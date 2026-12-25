# R8 retire le code inutilisé. Les bibliothèques (MapLibre, Room, Hilt, kotlinx.serialization, OkHttp)
# fournissent leurs propres règles.

# Le code est public : garder les noms ne coûte presque rien et rend les rapports d'erreur lisibles.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
