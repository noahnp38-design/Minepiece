# Usage : powershell -ExecutionPolicy Bypass -File tools/MakeMp4.ps1 -FramesDir <dossier de PNG> -Out <sortie.mp4> [-FrameMs 50]
# (ex. images du test GomuVisualTest : build/run/clientGameTest/gomu_video/1_pistol, 2 images par tick -> -FrameMs 25 = vitesse réelle, 50 = ralenti x2)
param(
	[Parameter(Mandatory = $true)][string]$FramesDir,
	[Parameter(Mandatory = $true)][string]$Out,
	[int]$FrameMs = 25
)
# Monte une vidéo MP4 (H.264) à partir des PNG d'un dossier (ordre alphabétique), avec l'encodeur de Windows
# (Windows.Media.Editing.MediaComposition) : aucun outil à installer.
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$methods = [System.WindowsRuntimeSystemExtensions].GetMethods()
$asTaskOp = ($methods | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
$asTaskAction = ($methods | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncAction' })[0]
$asTaskProg = ($methods | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperationWithProgress`2' })[0]
function Await($op, [Type]$type) {
	$t = $asTaskOp.MakeGenericMethod($type).Invoke($null, @($op))
	$t.Wait(-1) | Out-Null
	return $t.Result
}
[void][Windows.Media.Editing.MediaComposition, Windows.Media.Editing, ContentType = WindowsRuntime]
[void][Windows.Media.Editing.MediaClip, Windows.Media.Editing, ContentType = WindowsRuntime]
[void][Windows.Storage.StorageFile, Windows.Storage, ContentType = WindowsRuntime]
[void][Windows.Storage.StorageFolder, Windows.Storage, ContentType = WindowsRuntime]
[void][Windows.Media.Transcoding.TranscodeFailureReason, Windows.Media.Transcoding, ContentType = WindowsRuntime]

$frames = Get-ChildItem -Path $FramesDir -Filter *.png | Sort-Object Name
if ($frames.Count -eq 0) { throw "aucune image dans $FramesDir" }
$comp = New-Object Windows.Media.Editing.MediaComposition
$addClip = [System.Collections.Generic.ICollection[Windows.Media.Editing.MediaClip]].GetMethod("Add")
foreach ($f in $frames) {
	$file = Await ([Windows.Storage.StorageFile]::GetFileFromPathAsync($f.FullName)) ([Windows.Storage.StorageFile])
	$clip = Await ([Windows.Media.Editing.MediaClip]::CreateFromImageFileAsync($file, [TimeSpan]::FromMilliseconds($FrameMs))) ([Windows.Media.Editing.MediaClip])
	[void]$addClip.Invoke($comp.Clips, @($clip))
}
$outFull = [System.IO.Path]::GetFullPath($Out)
$dir = [System.IO.Path]::GetDirectoryName($outFull)
$name = [System.IO.Path]::GetFileName($outFull)
$folder = Await ([Windows.Storage.StorageFolder]::GetFolderFromPathAsync($dir)) ([Windows.Storage.StorageFolder])
$target = Await ($folder.CreateFileAsync($name, [Windows.Storage.CreationCollisionOption]::ReplaceExisting)) ([Windows.Storage.StorageFile])
$render = $comp.RenderToFileAsync($target, [Windows.Media.Editing.MediaTrimmingPreference]::Precise)
$t = $asTaskProg.MakeGenericMethod([Windows.Media.Transcoding.TranscodeFailureReason], [double]).Invoke($null, @($render))
$t.Wait(-1) | Out-Null
"{0} : {1} images, resultat {2}, {3:N0} octets" -f $name, $frames.Count, $t.Result, (Get-Item $outFull).Length
