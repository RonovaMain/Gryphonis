# Third-party notices

Gryphonis is © 2026 Ronova and licensed under the [GNU GPL v3 or later](LICENSE).
It uses the components below. Each remains under its own license and copyright.

**Modifications:** none of these libraries is modified; they are used as published on Maven.

| Component | Version | Source | License |
|---|---|---|---|
| AndroidX: Compose, Material 3, Material Icons, Core, Activity, Lifecycle, DataStore, Biometric, Fragment, Media3 | Compose BOM 2024.10.01, Media3 1.4.1 | https://github.com/androidx/androidx<br>https://github.com/androidx/media | Apache-2.0 |
| Kotlin, kotlinx.coroutines | coroutines 1.9.0 | https://github.com/JetBrains/kotlin<br>https://github.com/Kotlin/kotlinx.coroutines | Apache-2.0 |
| Coil | 2.7.0 | https://github.com/coil-kt/coil | Apache-2.0 |
| Apache Commons Net | 3.11.1 | https://commons.apache.org/proper/commons-net/ | Apache-2.0 |
| Apache Commons Compress | 1.24.0 | https://commons.apache.org/proper/commons-compress/ | Apache-2.0 |
| OkHttp, Okio | OkHttp 4.12.0 | https://github.com/square/okhttp<br>https://github.com/square/okio | Apache-2.0 |
| SMBJ, asn-one | SMBJ 0.13.0 | https://github.com/hierynomus/smbj<br>https://github.com/hierynomus/asn-one | Apache-2.0 |
| Zip4j | 2.11.5 | https://github.com/srikanth-lingala/zip4j | Apache-2.0 |
| Guava (via Media3) | — | https://github.com/google/guava | Apache-2.0 |
| JSch (mwiede fork), JZlib | 0.2.20 | https://github.com/mwiede/jsch | BSD-3-Clause |
| jBCrypt (inside JSch) | — | https://www.mindrot.org/projects/jBCrypt/ | ISC |
| Bouncy Castle | 1.78.1 | https://www.bouncycastle.org/ | Bouncy Castle License (MIT) |
| SLF4J (via SMBJ) | — | https://www.slf4j.org/ | MIT |
| MBassador (via SMBJ) | — | https://github.com/bennidi/mbassador | MIT |
| XZ for Java | 1.9 | https://tukaani.org/xz/java.html | Public domain |

Apache License 2.0 full text: [licenses/Apache-2.0.txt](licenses/Apache-2.0.txt)

## gocryptfs vault format

Gryphonis can open and create vaults compatible with [gocryptfs](https://github.com/rfjakob/gocryptfs).
This support is Gryphonis’s own Kotlin implementation; no gocryptfs source files are bundled.
The filename encryption implements EME, as in [rfjakob/eme](https://github.com/rfjakob/eme).
With thanks to the author of both projects; their MIT notice:

```
Copyright (c) 2015 Jakob Unterwurzacher (rfjakob)

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
documentation files (the "Software"), to deal in the Software without restriction, including without limitation
the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software,
and to permit persons to whom the Software is furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial portions
of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED
TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL
THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF
CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER
DEALINGS IN THE SOFTWARE.
```

## MIT (Bouncy Castle, SLF4J, MBassador)

```
Copyright (c) The Legion of the Bouncy Castle Inc.
Copyright (c) QOS.ch
Copyright (c) Benjamin Diedrichsen

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
documentation files (the "Software"), to deal in the Software without restriction, including without limitation
the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software,
and to permit persons to whom the Software is furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial portions
of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED
TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL
THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF
CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER
DEALINGS IN THE SOFTWARE.
```

## BSD-3-Clause (JSch, JZlib)

```
Copyright (c) 2002-2015 Atsuhiko Yamanaka, JCraft,Inc.
Copyright (c) ymnk, JCraft,Inc.
All rights reserved.

Redistribution and use in source and binary forms, with or without modification, are permitted provided that
the following conditions are met:

1. Redistributions of source code must retain the above copyright notice, this list of conditions and the
   following disclaimer.
2. Redistributions in binary form must reproduce the above copyright notice, this list of conditions and the
   following disclaimer in the documentation and/or other materials provided with the distribution.
3. The names of the authors may not be used to endorse or promote products derived from this software without
   specific prior written permission.

THIS SOFTWARE IS PROVIDED ``AS IS'' AND ANY EXPRESSED OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO,
THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT
SHALL JCRAFT, INC. OR ANY CONTRIBUTORS TO THIS SOFTWARE BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS
OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY
WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
```

## ISC (jBCrypt)

```
Copyright (c) 2006 Damien Miller <djm@mindrot.org>

Permission to use, copy, modify, and distribute this software for any purpose with or without fee is hereby
granted, provided that the above copyright notice and this permission notice appear in all copies.

THE SOFTWARE IS PROVIDED "AS IS" AND THE AUTHOR DISCLAIMS ALL WARRANTIES WITH REGARD TO THIS SOFTWARE
INCLUDING ALL IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS. IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR
ANY SPECIAL, DIRECT, INDIRECT, OR CONSEQUENTIAL DAMAGES OR ANY DAMAGES WHATSOEVER RESULTING FROM LOSS OF USE,
DATA OR PROFITS, WHETHER IN AN ACTION OF CONTRACT, NEGLIGENCE OR OTHER TORTIOUS ACTION, ARISING OUT OF OR IN
CONNECTION WITH THE USE OR PERFORMANCE OF THIS SOFTWARE.
```

## Shizuku API

`dev.rikka.shizuku:api` and `provider` 13.1.5, MIT License, Copyright (c) Rikka.
https://github.com/RikkaApps/Shizuku-API
