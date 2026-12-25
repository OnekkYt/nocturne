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
	$net = $asStream.Invoke($null, @($stream)) # a direct call finds no overload for this stream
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
	$asStream = @([System.IO.WindowsRuntimeStreamExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsStreamForRead' -and $_.GetParameters().Count -eq 1 })[0]
	$manager = Await ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])
} catch {
	$out.WriteLine('fatal ' + (Clean $_))
	exit 1
}

$song = $null
$art = ''
$artTries = 0
while ($null -ne ($command = [Console]::In.ReadLine())) {
	try {
		$session = @($manager.GetSessions() | Where-Object { $_.SourceAppUserModelId -match 'spotify' })[0]
		if (-not $session) { $session = $manager.GetCurrentSession() }
		if (-not $session) { $song = $null; $out.WriteLine(''); continue }
		if ($command -eq 'play-pause') { $null = Await ($session.TryTogglePlayPauseAsync()) ([bool]) }
		if ($command -eq 'next') { $null = Await ($session.TrySkipNextAsync()) ([bool]) }
		if ($command -eq 'previous') { $null = Await ($session.TrySkipPreviousAsync()) ([bool]) }
		if ($command -ne 'metadata') { $out.WriteLine(''); continue }

		$media = Await ($session.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
		$playback = $session.GetPlaybackInfo()
		$time = $session.GetTimelineProperties()
		$playing = [string]$playback.PlaybackStatus -eq 'Playing'
		$position = $time.Position.Ticks
		# Players only report the position now and then, so add the time since the last report.
		if ($playing -and $time.LastUpdatedTime.Year -gt 2000) {
			$rate = if ($playback.PlaybackRate) { $playback.PlaybackRate } else { 1 }
			$position += [Math]::Max(0, ([DateTimeOffset]::UtcNow - $time.LastUpdatedTime).Ticks) * $rate
		}

		$name = (Clean $media.Title) + $sep + (Clean $media.Artist)
		$cover = '='
		if ($name -ne $song) { $song = $name; $art = ''; $artTries = 12; $cover = '' }
		# The cover often arrives a little after the title.
		if ($artTries -gt 0) {
			$artTries--
			try { $new = Cover $media } catch { $new = '' }
			if ($new -and $new -ne $art) { $art = $new; $cover = $new }
		}
		$status = if ($playing) { 'Playing' } else { 'Paused' }
		$out.WriteLine((@($status, [long]($position / 10), [long](($time.EndTime - $time.StartTime).Ticks / 10), $name, (Clean $media.AlbumTitle), $cover) -join $sep))
	} catch {
		$out.WriteLine('error ' + (Clean $_))
	}
}
