$ErrorActionPreference='Stop'
$taskName='TalentGraph-Workflow'
$taskRoot=(Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$scriptPath=(Resolve-Path (Join-Path $PSScriptRoot 'orchestrator.py')).Path
$pythonPath=(Get-Command python.exe).Source
& $pythonPath -I -B $scriptPath init
if ($LASTEXITCODE -ne 0) {throw 'Checkpoint initialization failed'}
$identity=[Security.Principal.WindowsIdentity]::GetCurrent().Name
if(Get-ScheduledTask -TaskName $taskName -TaskPath '\' -ErrorAction SilentlyContinue){throw 'Named task exists; verify owner and action before replacement.'}
$windowlessPython=(Get-Item (Join-Path (Split-Path $pythonPath) 'pythonw.exe')).FullName
$action=New-ScheduledTaskAction -Execute $windowlessPython -Argument ('-I -B "'+$scriptPath+'" tick') -WorkingDirectory $taskRoot
$timer=New-ScheduledTaskTrigger -Once -At (Get-Date).AddMinutes(1) -RepetitionInterval (New-TimeSpan -Minutes 2)
$loginTrigger=New-ScheduledTaskTrigger -AtLogOn -User $identity
$settings=New-ScheduledTaskSettingsSet -StartWhenAvailable -MultipleInstances IgnoreNew -ExecutionTimeLimit (New-TimeSpan -Hours 2) -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries
$principal=New-ScheduledTaskPrincipal -UserId $identity -LogonType Interactive -RunLevel Limited
Register-ScheduledTask -TaskName $taskName -TaskPath '\' -Action $action -Trigger @($timer,$loginTrigger) -Settings $settings -Principal $principal -Description 'TalentGraph local quota/checkpoint dispatcher. Current user only.' | Select-Object TaskName,State
Start-ScheduledTask -TaskName $taskName -TaskPath '\'
