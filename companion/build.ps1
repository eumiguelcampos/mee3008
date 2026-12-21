# Monta o APK do companion (celular) sem Gradle. Saída: build\mee3008-mensagens.apk
$ErrorActionPreference = 'Stop'
$raiz = $PSScriptRoot
$bt   = 'C:\Pojetos IA\TV\android-tools\build-tools\android-14'
$jar  = 'C:\Pojetos IA\TV\android-tools\platform\android-13\android.jar'
$out  = Join-Path $raiz ('build\' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Force "$out\classes", "$out\dex" | Out-Null

& "$bt\aapt2.exe" link -o "$out\base.apk" -I $jar --manifest "$raiz\AndroidManifest.xml" `
    --min-sdk-version 24 --target-sdk-version 33 --version-code 1 --version-name 0.1.0
if ($LASTEXITCODE) { throw 'aapt2 falhou' }
$fontes = Get-ChildItem "$raiz\src" -Recurse -Filter *.java | ForEach-Object FullName
& javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$jar;$bt\core-lambda-stubs.jar" -d "$out\classes" $fontes
if ($LASTEXITCODE) { throw 'javac falhou' }
$classes = Get-ChildItem "$out\classes" -Recurse -Filter *.class | ForEach-Object FullName
& java -cp "$bt\lib\d8.jar" com.android.tools.r8.D8 --release --min-api 24 --lib $jar --output "$out\dex" $classes
if ($LASTEXITCODE) { throw 'd8 falhou' }
Push-Location "$out\dex"; & jar uf "$out\base.apk" classes.dex; Pop-Location
& "$bt\zipalign.exe" -f -p 4 "$out\base.apk" "$out\alinhado.apk"
if ($LASTEXITCODE) { throw 'zipalign falhou' }
& java -jar "$bt\lib\apksigner.jar" sign --ks (Join-Path $raiz '..\android\chave-teste.jks') --ks-pass pass:mee-teste --key-pass pass:mee-teste --out "$out\mee3008-mensagens.apk" "$out\alinhado.apk"
if ($LASTEXITCODE) { throw 'apksigner falhou' }
Copy-Item "$out\mee3008-mensagens.apk" (Join-Path $raiz 'build\mee3008-mensagens.apk') -Force
Write-Host "APK: $raiz\build\mee3008-mensagens.apk"
