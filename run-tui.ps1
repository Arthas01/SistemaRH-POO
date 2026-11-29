# Nao usa $ErrorActionPreference = "Stop" global porque no Windows PowerShell 5.1
# qualquer saida em stderr de comandos nativos (como java -version ou avisos do javac)
# gera NativeCommandError e aborta o script.
$ErrorActionPreference = "Continue"
Set-Location -Path $PSScriptRoot

[Console]::InputEncoding  = [System.Text.Encoding]::UTF8
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

if (-not (Test-Path "bin")) {
    New-Item -ItemType Directory -Path "bin" | Out-Null
}

Write-Host "Compilando SistemaRH (TUI)..." -ForegroundColor Cyan
$sourceFiles = @(
    Get-ChildItem -Path "src" -Recurse -Filter "*.java" | ForEach-Object { $_.FullName }
)
& javac -encoding UTF-8 -d bin $sourceFiles
if ($LASTEXITCODE -ne 0) {
    Write-Host "Falha na compilacao (codigo $LASTEXITCODE)." -ForegroundColor Red
    exit $LASTEXITCODE
}

$win32Sig = @"
[DllImport("kernel32.dll", SetLastError = true)]
public static extern IntPtr GetStdHandle(int nStdHandle);

[DllImport("kernel32.dll", SetLastError = true)]
public static extern bool GetConsoleMode(IntPtr hConsoleHandle, out uint lpMode);

[DllImport("kernel32.dll", SetLastError = true)]
public static extern bool SetConsoleMode(IntPtr hConsoleHandle, uint dwMode);
"@

$WinCon = Add-Type -MemberDefinition $win32Sig -Name "SistemaRhWinCon" -Namespace "Win32" -PassThru
$hIn  = $WinCon::GetStdHandle(-10)
$hOut = $WinCon::GetStdHandle(-11)

[uint32]$origIn  = 0
[uint32]$origOut = 0
$WinCon::GetConsoleMode($hIn,  [ref]$origIn)  | Out-Null
$WinCon::GetConsoleMode($hOut, [ref]$origOut) | Out-Null

$esc = [char]27

try {
    # Desativa LineInput (0x0002), EchoInput (0x0004), ProcessedInput (0x0001) e QuickEditMode (0x0040)
    # Ativa WindowInput (0x0008), MouseInput (0x0010), ExtendedFlags (0x0080) e VirtualTerminalInput (0x0200)
    [uint32]$clearFlags = 0x0001 -bor 0x0002 -bor 0x0004 -bor 0x0040
    [uint32]$setFlags   = 0x0008 -bor 0x0010 -bor 0x0080 -bor 0x0200
    [uint32]$rawIn      = ($origIn -band (-bnot $clearFlags)) -bor $setFlags
    [uint32]$vtOut      = $origOut -bor 0x0004

    $WinCon::SetConsoleMode($hIn,  $rawIn) | Out-Null
    $WinCon::SetConsoleMode($hOut, $vtOut) | Out-Null

    # Detecta versao do Java via cmd.exe para evitar NativeCommandError no PowerShell 5.1
    $javaVerOut = (cmd /c "java -version 2>&1") -join "`n"
    $jvmArgs = @()
    if ($javaVerOut -match '"(\d+)') {
        if ([int]$Matches[1] -ge 22) {
            $jvmArgs += "--enable-native-access=ALL-UNNAMED"
        }
    }

    & java @jvmArgs -cp bin src.TuiMain
}
finally {
    # Restaura o console ao sair (compativel com PowerShell 5.1 e PowerShell 7+)
    [Console]::Write("$esc[?1006l$esc[?1002l$esc[?1000l$esc[?25h$esc[0m$esc[?1049l")
    $WinCon::SetConsoleMode($hIn,  $origIn)  | Out-Null
    $WinCon::SetConsoleMode($hOut, $origOut) | Out-Null
}
