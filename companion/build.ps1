# Monta o APK do companion (celular) sem Gradle. Saída: build\mee3008-mensagens.apk
$ErrorActionPreference = 'Stop'
$raiz = $PSScriptRoot
$bt   = 'C:\Pojetos IA\TV\android-tools\build-tools\android-14'
$jar  = 'C:\Pojetos IA\TV\android-tools\platform\android-13\android.jar'
$out  = Join-Path $raiz ('build\' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Force "$out\classes", "$out\dex" | Out-Null

& "$bt\aapt2.exe" compile --dir "$raiz\res" -o "$out\res.zip"
if ($LASTEXITCODE) { throw 'aapt2 compile falhou' }
& "$bt\aapt2.exe" link "$out\res.zip" -o "$out\base.apk" -I $jar --manifest "$raiz\AndroidManifest.xml" `
    --min-sdk-version 24 --target-sdk-version 33 --version-code 2 --version-name 0.2.0 --java "$out\gen"
if ($LASTEXITCODE) { throw 'aapt2 falhou' }
$fontes = Get-ChildItem "$raiz\src", "$out\gen" -Recurse -Filter *.java | ForEach-Object FullName
& javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$jar;$bt\core-lambda-stubs.jar" -d "$out\classes" $fontes
if ($LASTEXITCODE) { throw 'javac falhou' }
$classes = Get-ChildItem "$out\classes" -Recurse -Filter *.class | ForEach-Object FullName
& java -cp "$bt\lib\d8.jar" com.android.tools.r8.D8 --release --min-api 24 --lib $jar --output "$out\dex" $classes
if ($LASTEXITCODE) { throw 'd8 falhou' }
& python -I 'C:\Pojetos IA\mee-home\tools-corrigir-zip.py' "$out\base.apk" "$out\sem-dex.apk"
Push-Location "$out\dex"; & jar uf "$out\sem-dex.apk" classes.dex; Pop-Location
& "$bt\zipalign.exe" -f -p 4 "$out\sem-dex.apk" "$out\alinhado.apk"
if ($LASTEXITCODE) { throw 'zipalign falhou' }
& java -jar "$bt\lib\apksigner.jar" sign --ks (Join-Path $raiz '..\android\chave-teste.jks') --ks-pass pass:mee-teste --key-pass pass:mee-teste --out "$out\mee3008-mensagens.apk" "$out\alinhado.apk"
if ($LASTEXITCODE) { throw 'apksigner falhou' }
Copy-Item "$out\mee3008-mensagens.apk" (Join-Path $raiz 'build\mee3008-mensagens.apk') -Force
Write-Host "APK: $raiz\build\mee3008-mensagens.apk"
