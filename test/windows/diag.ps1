# Run by WindowsMedia.java with -Command, so this file must not contain double quotes.
# Reads one command per line and answers each with one line, ends when the game closes the pipe.
$ErrorActionPreference = 'Stop'
$utf8 = New-Object System.Text.UTF8Encoding $false
$out = New-Object System.IO.StreamWriter ([Console]::OpenStandardOutput()), $utf8
$out.NewLine = [string][char]10
$out.AutoFlush = $true
$sep = [string][char]31

function Await($operation, $type) {
	$task = $asTask.MakeGenericMethod($type).Invoke($null, @($operation))
	if (-not $task.Wait(2000)) { throw 'Windows did not answer in time' }
	$task.Result
}

function Clean($text) { ([string]$text) -replace '[\x00-\x1f]', ' ' }

function Cover($media) {
	if (-not $media.Thumbnail) { return '' }
	$stream = Await ($media.Thumbnail.OpenReadAsync()) ([Windows.Storage.Streams.IRandomAccessStreamWithContentType])
	$net = [System.IO.WindowsRuntimeStreamExtensions]::AsStreamForRead($stream)
	$memory = New-Object System.IO.MemoryStream
	try {
		$net.CopyTo($memory)
		'data:;base64,' + [Convert]::ToBase64String($memory.ToArray())
	} finally {
		$net.Dispose()
	}
}

try {
	Add-Type -AssemblyName System.Runtime.WindowsRuntime
	$null = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType = WindowsRuntime]
	$null = [Windows.Storage.Streams.IRandomAccessStreamWithContentType, Windows.Storage.Streams, ContentType = WindowsRuntime]
	$asTask = @([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
		$_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'
	})[0]
	$manager = Await ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])
} catch {
	$out.WriteLine('fatal ' + (Clean $_))
	exit 1
}


Start-Sleep 12
$session = $manager.GetCurrentSession()
$out.WriteLine('app ' + $session.SourceAppUserModelId)
$media = Await ($session.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
$out.WriteLine('thumb [' + $media.Thumbnail + ']')
try { $stream = Await ($media.Thumbnail.OpenReadAsync()) ([Windows.Storage.Streams.IRandomAccessStreamWithContentType]); $out.WriteLine('stream [' + $stream + '] ' + $stream.Size) } catch { $out.WriteLine('open: ' + $_) }
try { $n = [System.IO.WindowsRuntimeStreamExtensions]::AsStreamForRead($stream); $out.WriteLine('direct ok ' + $n.Length) } catch { $out.WriteLine('direct: ' + $_) }
try { $m = @([System.IO.WindowsRuntimeStreamExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsStreamForRead' -and $_.GetParameters().Count -eq 1 })[0]; $n = $m.Invoke($null, @($stream)); $b = New-Object System.IO.MemoryStream; $n.CopyTo($b); $out.WriteLine('reflect ok ' + $b.Length) } catch { $out.WriteLine('reflect: ' + $_) }
