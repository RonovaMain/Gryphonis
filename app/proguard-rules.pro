# Copyright (c) 2026 Ronova
# proguard-rules.pro is part of Gryphonis.
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, either version 3 of the License, or
# (at your option) any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
# GNU General Public License for more details.
#
# You should have received a copy of the GNU General Public License
# along with this program.  If not, see <https://www.gnu.org/licenses/>.

-keepattributes *Annotation*, SourceFile, LineNumberTable
-keep class org.apache.commons.net.** { *; }
-dontwarn org.apache.commons.net.**
-dontwarn javax.**
-dontwarn java.lang.invoke.**
-dontwarn org.checkerframework.**
-dontwarn com.google.errorprone.**
-dontwarn com.google.j2objc.annotations.**
-dontwarn javax.annotation.**
-dontwarn androidx.media3.**

# commons-compress: необязательные зависимости (zstd, brotli, asm и т.п.) мы не подключаем
-dontwarn org.apache.commons.compress.**
-dontwarn org.apache.commons.codec.**
-dontwarn org.apache.commons.io.**
-dontwarn org.apache.commons.lang3.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
-dontwarn org.objectweb.asm.**
-dontwarn org.tukaani.xz.**
-dontwarn org.osgi.**
# ContentProvider для стриминга файлов из архивов и FTP
-keep class dev.ronova.gryphonis.stream.StreamProvider { *; }

# SFTP (JSch): алгоритмы подгружаются по именам классов
-keep class com.jcraft.jsch.** { *; }
-dontwarn com.jcraft.jsch.**
-dontwarn org.ietf.jgss.**
-dontwarn org.slf4j.**
-dontwarn org.apache.logging.log4j.**
-dontwarn com.sun.jna.**
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**

# SMB (smbj): шина событий mbassador находит обработчики через рефлексию
-keep class com.hierynomus.** { *; }
-keep class net.engio.mbassy.** { *; }
-dontwarn com.hierynomus.**
-dontwarn net.engio.mbassy.**
-dontwarn com.sun.security.**
-dontwarn sun.security.**

# ZIP с паролем (zip4j)
-keep class net.lingala.zip4j.** { *; }
-dontwarn net.lingala.zip4j.**

# Shizuku user service
-keep class dev.ronova.gryphonis.shizuku.** { *; }
