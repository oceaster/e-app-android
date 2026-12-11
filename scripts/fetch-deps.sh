#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build
fetch() {
 local name="$1" digest="$2" url="$3"
 if [ ! -f "build/$name.jar" ]; then curl --fail --location --proto '=https' "$url" -o "build/$name.jar"; fi
 echo "$digest  build/$name.jar" | sha256sum --check --status
}
fetch ecj 14c46ddc2e511c46c998da728f6a80f13a689c920f3832402f7ad150f6a6188d https://repo.maven.apache.org/maven2/org/eclipse/jdt/ecj/3.44.0/ecj-3.44.0.jar
fetch websocket eae29213e4f16515639c28957200f011b3967fffcada1962cf0255d24919c22f https://repo.maven.apache.org/maven2/org/java-websocket/Java-WebSocket/1.6.0/Java-WebSocket-1.6.0.jar
fetch slf4j d3ef575e3e4979678dc01bf1dcce51021493b4d11fb7f1be8ad982877c16a1c0 https://repo.maven.apache.org/maven2/org/slf4j/slf4j-api/1.7.36/slf4j-api-1.7.36.jar
