"""Local, one-shot TalentGraph dispatcher. All persisted times are UTC."""
import argparse
import contextlib
import datetime as dt
import hashlib
import json
import msvcrt
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import uuid

ROOT = Path(__file__).resolve().parents[2]
COORD = ROOT / "docs/coordination"
DATA = COORD / "automation"
TASK = "TalentGraph-Workflow"
AGENTS = ("codex", "antigravity")
UTC = dt.timezone.utc
FLAGS = subprocess.CREATE_NO_WINDOW
def now():
    return dt.datetime.now(UTC)
def iso(t):
    return t.isoformat(timespec="seconds")
def timed(s):
    value = dt.datetime.fromisoformat(s.replace("Z", "+00:00"))
    if value.tzinfo is None:
        raise ValueError("Use a timestamp with timezone")
    return value.astimezone(UTC)
def path(name):
    return DATA / (name.upper() + "-CHECKPOINT.json" if name in AGENTS else "SCHEDULER-STATUS.json")
def read(name):
    return json.loads(path(name).read_text(encoding="utf8"))
def write(name, obj):
    obj["updatedAt"] = iso(now())
    with tempfile.NamedTemporaryFile(mode="w", encoding="utf8", dir=DATA, delete=False) as f:
        json.dump(obj,f,indent=2,ensure_ascii=False)
        f.flush()
        os.fsync(f.fileno())
    os.replace(f.name,path(name))
@contextlib.contextmanager
def lock(name):
    with (DATA / (name+".lock")).open("a+b") as f:
        f.seek(0)
        try:
            msvcrt.locking(f.fileno(),msvcrt.LK_NBLCK,1)
        except OSError:
            yield False
            return
        try:
            yield True
        finally:
            f.seek(0)
            msvcrt.locking(f.fileno(),msvcrt.LK_UNLCK,1)
def log(event):
    p=DATA/"scheduler.log"
    if p.exists() and p.stat().st_size>65536:
        os.replace(p,DATA/"scheduler.previous.log")
    with p.open("a",encoding="utf8") as f:
        f.write(iso(now())+" "+event+"\n")
def snapshot():
    board=(ROOT/"docs/TASK-BOARD.md").read_text(encoding="utf8")
    rows=re.findall(r"^\| M[\d.]+ \| (TG-\d{3}) \| [^|]+ \| ([A-Z_]+) \|",board,re.M)
    if len(dict(rows))!=58:
        raise ValueError("Incomplete board")
    active=next(((k,v) for k,v in rows if v!="ACCEPTED"),("TG-058","ACCEPTED"))
    k,v=active
    folder=COORD/"tasks"/k
    flow=(COORD/"WORKFLOW-STATUS.md").read_text(encoding="utf8")
    # Ignore future-state instructions; only a current status statement is terminal.
    final=k=="TG-058" and (v in {"ACCEPTED","READY_FOR_FINAL_ACCEPTANCE"} or bool(re.search(
        r"(?im)^TG-058(?: v[\d.]+)? (?:is )?READY_FOR_FINAL_ACCEPTANCE\b",flow)))
    return k,v,sum(v=="ACCEPTED" for _,v in rows),folder,flow,final
def init():
    DATA.mkdir(parents=True,exist_ok=True)
    k,v,_,folder,_,_=snapshot()
    for agent in AGENTS:
        if not path(agent).exists():
            write(agent,dict(agent=agent,taskId=k,workflowState=v,sessionId=None,lastCompletedAction="Checkpoint initialized",remainingWork="Read task brief and current handoff",relevantFiles=["AGENTS.md","docs/coordination/WORKFLOW-STATUS.md",str((folder/"TASK-BRIEF.md").relative_to(ROOT).as_posix())],pendingReviewFindings=[],dependencies=["Independent review before technical acceptance"],quotaStatus="UNKNOWN",resetTime=None,nextRunTime=None,retryCount=0,lastSuccess=None,lastFailure=None,inFlight=False,completedKey=None))
    if not path("status").exists():
        write("status",dict(mode="RUNNING",launcher="external",lastTick=None,activeAgent=None,lastOutcome="INITIALIZED",nextCheck=None,testResults="NOT_RUN",recordedCostUsd="0.000000"))
def taskctl(option):
    return subprocess.run(["schtasks.exe","/Change","/TN",TASK,option],capture_output=True,creationflags=FLAGS).returncode
MAX_RETRIES = 6
EXEC_TOKEN = r"(?:^|\s)exec(?:\s|$)"

def busy():
    ps="@(Get-CimInstance Win32_Process -ErrorAction Stop | Where-Object { ($_.Name -eq 'codex.exe' -or $_.Name -eq 'node.exe') -and $_.CommandLine -match '%s' }).Count" % EXEC_TOKEN
    r=subprocess.run(["powershell.exe","-NoProfile","-NonInteractive","-Command",ps],capture_output=True,text=True,timeout=30,creationflags=FLAGS)
    return r.returncode!=0 or not r.stdout.strip().isdigit() or int(r.stdout.strip())>0
def retry(cp,reason,reset=None,at=None):
    at=at or now()
    cp["retryCount"]+=1
    delay=dt.timedelta(minutes=min(360,30*2**min(5,cp["retryCount"]-1)))
    due=max(at+dt.timedelta(minutes=5),timed(reset)+dt.timedelta(minutes=5)) if reset else at+delay
    cp.update(lastFailure={"time":iso(at),"reason":reason},quotaStatus="LIMITED" if reason=="QUOTA" else cp["quotaStatus"],resetTime=reset,nextRunTime=iso(due) if cp["retryCount"] < MAX_RETRIES else None,inFlight=False)
def decision(status,cp,k,state,folder,flow,key):
    if status["mode"]!="RUNNING":return status["mode"]
    if status["launcher"]!="scheduler":return "EXTERNAL_WRITER"
    if cp["inFlight"]:return "RECONCILE_INTERRUPTED_RUN"
    if cp["retryCount"] >= MAX_RETRIES:return "MAX_RETRIES_EXCEEDED"
    if cp["nextRunTime"] and timed(cp["nextRunTime"])>now():return "BACKOFF"
    if state not in {"IN_PROGRESS","READY","CHANGES_REQUESTED"}:return "DEPENDENCY"
    if not (folder/"TASK-BRIEF.md").is_file():return "NO_BRIEF"
    if state=="CHANGES_REQUESTED" and not (folder/"REVIEW-REPORT.md").is_file():return "NO_REVIEW"
    if not any(k in line and re.search(r"\b(IMPLEMENTING|IN_PROGRESS|READY|CHANGES_REQUESTED)\b",line) for line in flow.splitlines()):return "HANDOFF_MISMATCH"
    return "ALREADY_PROCESSED" if cp["completedKey"]==key else "DISPATCH"
def detect(text, at=None):
    if re.search(r"usage.limit|quota.exhaust|rate.limit|insufficient.quota|too many requests",text,re.I):
        match=re.search(r"(?:resets?_at|resets? at|retry.at)[^0-9]{0,8}(\d{4}-\d\d-\d\d[T ][\d:]+(?:\.\d+)?(?:Z|[+-]\d\d:\d\d))",text,re.I)
        if match:
            return "QUOTA",match[1]
        match = re.search(r"\btry again at\s+(1[0-2]|0?[1-9]):([0-5]\d)\s*(AM|PM)\b", text, re.I)
        if match:
            local = (at or now()).astimezone()
            hour = int(match[1]) % 12 + (12 if match[3].upper() == "PM" else 0)
            wall = local.replace(tzinfo=None, hour=hour, minute=int(match[2]), second=0, microsecond=0)
            if wall.astimezone() <= local:
                wall += dt.timedelta(days=1)
            return "QUOTA", iso(wall.astimezone(UTC))
        return "QUOTA",None
    if re.search(r"(session|thread|rollout).{0,50}(not found|does not exist)",text,re.I):return "SESSION_MISSING",None
    return "AGENT_FAILURE",None
def windows_status():
    cmd = ("$ErrorActionPreference='Stop'; $t=Get-ScheduledTask -TaskPath '\\' -TaskName 'TalentGraph-Workflow'; "
           "$i=$t|Get-ScheduledTaskInfo; [pscustomobject]@{state=[string]$t.State;"
           "nextScheduledExecution=$i.NextRunTime.ToString('o');lastScheduledExecution=$i.LastRunTime.ToString('o');"
           "lastTaskResult=$i.LastTaskResult;startWhenAvailable=$t.Settings.StartWhenAvailable;"
           "missed=$i.NumberOfMissedRuns}|ConvertTo-Json -Compress")
    r=subprocess.run(["powershell.exe","-NoProfile","-NonInteractive","-Command",cmd],capture_output=True,text=True,timeout=30,creationflags=FLAGS)
    return json.loads(r.stdout) if not r.returncode else {"state":"UNAVAILABLE"}
def observe_host(status):
    """Read Windows' local connectivity assessment; never contact an AI service."""
    cmd = ("$ErrorActionPreference='Stop'; "
           "$boot=(Get-CimInstance Win32_OperatingSystem).LastBootUpTime.ToUniversalTime(); "
           "$profiles=@(Get-NetConnectionProfile); "
           "$online=@($profiles | Where-Object { $_.IPv4Connectivity -eq 'Internet' "
           "-or $_.IPv6Connectivity -eq 'Internet' }).Count -gt 0; "
           "[pscustomobject]@{boot=$boot.ToString('o');online=$online}|ConvertTo-Json -Compress")
    try:
        result = subprocess.run(["powershell.exe","-NoProfile","-NonInteractive","-Command",cmd],
                                capture_output=True,text=True,timeout=30,creationflags=FLAGS,check=True)
        sample = json.loads(result.stdout)
        timed(sample["boot"])
        if not isinstance(sample["online"],bool):
            raise ValueError("Invalid connectivity sample")
    except (KeyError, ValueError, OSError, subprocess.SubprocessError):
        return "HOST_STATUS_UNKNOWN"
    previous = status.get("hostSample")
    if previous != sample:
        status["hostSample"] = sample
        log(f"HOST_SAMPLE boot={sample['boot']} internet={sample['online']}")
    return "ONLINE" if sample["online"] else "OFFLINE"

def run_codex(cp,k):
    # Only the verified subscription client is supported. No env, config or CLI fallback to API billing.
    node=shutil.which("node.exe")
    if not node: return False,"CLIENT_MISSING",None
    entry=Path(node).parent/"node_modules/@openai/codex/bin/codex.js"
    if not entry.is_file():return False,"CLIENT_MISSING",None
    env={k:v for k,v in os.environ.items() if not any(x in k.upper() for x in ("API_KEY","BASE_URL","API_BASE","AUTH_TOKEN","ACCESS_TOKEN"))}
    cli=[node,str(entry)]
    auth=subprocess.run(cli+["login","status"],cwd=ROOT,env=env,capture_output=True,timeout=45,creationflags=FLAGS)
    if auth.returncode or b"Logged in using ChatGPT" not in auth.stdout+auth.stderr:return False,"SUBSCRIPTION_UNVERIFIED",None
    cmd=cli+["--ask-for-approval","never","-c",'forced_login_method="chatgpt"',"-c",'model_provider="openai"',"exec","--ignore-user-config","--sandbox","workspace-write","--json"]
    if cp["sessionId"]:cmd+=["resume",str(uuid.UUID(cp["sessionId"]))]
    prompt=f"Continue only {k} in this TalentGraph workspace. Read AGENTS.md, docs/coordination/PROTOCOL.md, the current brief, workflow status and CODEX-CHECKPOINT.json. Reconcile existing artifacts before writing. Stay inside the current authorized task. Run ordinary builds, functional tests and defensive code checks. Leave exploit development, offensive automation and any expense, system install, destructive action, release-manager Git action or external deployment out of scope. Use mock only. Do not launch another agent, alter scheduler controls, start a background job or pass an independent review gate. Record evidence and handoff and exit."
    proc=subprocess.Popen(cmd+["-"],cwd=ROOT,env=env,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,encoding="utf8",errors="replace",creationflags=FLAGS)
    proc.stdin.write(prompt);proc.stdin.close()
    failure=None;done=False
    for line in proc.stdout:
        try:e=json.loads(line)
        except ValueError:
            classified=detect(line[:4096])
            if classified[0]!="AGENT_FAILURE":failure=classified
            continue
        typ=e.get("type","")
        if typ=="thread.started":
            cp["sessionId"]=str(uuid.UUID(e["thread_id"]));write("codex",cp)
        if typ=="turn.completed":done=True
        if typ in {"error","turn.failed"}:failure=detect(json.dumps(e))
    rc=proc.wait()
    if rc or not done:return (False,*(failure or ("AGENT_FAILURE",None)))
    return True,"COMPLETED",None
def flags():
    if (DATA/"stop.flag").exists():return "STOPPED"
    if (DATA/"pause.flag").exists():return "PAUSED"
    return "RUNNING"
def finish(status,reason):
    status.update(mode=flags(),activeAgent=None,lastTick=iso(now()),lastOutcome=reason,nextCheck=iso(now()+dt.timedelta(minutes=2)) if flags()=="RUNNING" else None)
    write("status",status)
    log(reason)
def tick():
    with lock("writer") as held:
        if not held:return "BUSY"
        k,state,count,folder,flow,final=snapshot()
        status=read("status")
        status.update(taskId=k,workflowState=state,progress=f"{count}/58",mode=flags())
        if final:
            (DATA/"stop.flag").touch()
            rc=taskctl("/Disable")
            finish(status,"FINAL_STOP" if not rc else "FINAL_STOP_DISABLE_FAILED")
            return status["lastOutcome"]
        cp=read("codex")
        connectivity=observe_host(status)
        for name in AGENTS:
            data=cp if name=="codex" else read(name)
            if data["taskId"]!=k:
                if data["inFlight"]:
                    finish(status,"RECONCILE_INTERRUPTED_RUN")
                    return status["lastOutcome"]
                data.update(taskId=k,sessionId=None,completedKey=None,lastCompletedAction="Previous task advanced on board")
            data.update(workflowState=state,relevantFiles=["AGENTS.md","docs/coordination/WORKFLOW-STATUS.md",f"docs/coordination/tasks/{k}/TASK-BRIEF.md"],remainingWork="Inspect current brief and handoff" if name=="codex" else "Provide independent brief/review through Antigravity workspace channel")
            review=folder/"REVIEW-REPORT.md"
            data["pendingReviewFindings"]=sorted(set(re.findall(r"TG\d+-F-\d+",review.read_text(encoding="utf8")))) if state=="CHANGES_REQUESTED" and review.is_file() else []
            if name=="antigravity" and data["nextRunTime"] and timed(data["nextRunTime"])<=now():
                data["remainingWork"]="Retry due; awaiting external Antigravity runner"
            write(name,data)
        # Only substantive input changes create new work; the implementation report cannot trigger itself.
        h=hashlib.sha256()
        for f in ("TASK-BRIEF.md","REVIEW-REPORT.md"):
            if (folder/f).is_file():h.update((folder/f).read_bytes())
        key=k+":"+state+":"+h.hexdigest()
        status["launcher"]="scheduler" if (DATA/"scheduler-writer.flag").exists() else "external"
        reason=decision(status,cp,k,state,folder,flow,key)
        if reason!="DISPATCH":
            finish(status,reason);return reason
        if connectivity!="ONLINE":
            finish(status,connectivity);return connectivity
        if busy():finish(status,"EXISTING_CLI");return "EXISTING_CLI"
        if flags()!="RUNNING":finish(status,flags());return flags()
        if cp["nextRunTime"]:
            log(f"RETRY_START agent=codex task={k} due={cp['nextRunTime']}")
        cp.update(inFlight=True,lastCompletedAction="Authorized attempt claimed")
        write("codex",cp)
        status.update(activeAgent="codex",lastOutcome="RUNNING_CODEX")
        write("status",status)
        try:ok,reason,reset=run_codex(cp,k)
        except (OSError,ValueError,subprocess.SubprocessError):ok,reason,reset=False,"LAUNCH_OR_STREAM_FAILURE",None
        if ok:
            cp.update(inFlight=False,completedKey=key,lastSuccess=iso(now()),retryCount=0,nextRunTime=None,resetTime=None,quotaStatus="AVAILABLE",lastCompletedAction="Codex turn completed; verify artifacts and independent review",remainingWork="Read implementation report and check quality gates")
        else:
            retry(cp,reason,reset)
            if reason=="SESSION_MISSING":cp["sessionId"]=None
            if cp["retryCount"] >= MAX_RETRIES:reason="MAX_RETRIES_EXCEEDED"
        write("codex",cp);finish(status,reason);return reason
def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("action",choices=["init","tick","status","pause","resume","stop","delegate","external","quota","failure","success","reconcile"])
    parser.add_argument("--agent",choices=AGENTS,default="codex")
    parser.add_argument("--reset")
    parser.add_argument("--session",type=uuid.UUID,help="Verified project session UUID from the external runner")
    args=parser.parse_args()
    if args.action=="init":init();return
    if args.action=="tick":print(tick());return
    if args.action=="status":
        k,state,n,folder,flow,final=snapshot()
        result={**read("status"),"mode":flags(),"taskId":k,"workflowState":state,"progress":f"{n}/58","handoff":flow.strip(),"lastImplementationReport":str(folder/"IMPLEMENTATION-REPORT.md") if (folder/"IMPLEMENTATION-REPORT.md").exists() else None,"checkpoints":[read(x) for x in AGENTS]}
        result.update(windowsTask=windows_status(),codexExecDetected=busy(),antigravityLauncher="External reviewer; headless CLI unverified")
        print(json.dumps(result,indent=2,ensure_ascii=True));return
    if args.action in {"pause","stop"}:
        (DATA/("pause.flag" if args.action=="pause" else "stop.flag")).touch()
        if args.action=="stop" and taskctl("/Disable"):raise SystemExit("Dispatch stopped; task disable failed")
        print(flags());return
    with lock("writer") as held:
        if not held:raise SystemExit("Worker active; retry control after its handoff")
        if args.action=="resume":
            if snapshot()[-1]:raise SystemExit("Final acceptance boundary")
            if taskctl("/Enable"):raise SystemExit("Could not enable project task")
            for f in ("pause.flag","stop.flag"):(DATA/f).unlink(missing_ok=True)
        elif args.action=="delegate":
            if busy():raise SystemExit("Existing Codex exec detected; keep current writer")
            (DATA/"scheduler-writer.flag").touch()
        elif args.action=="external":(DATA/"scheduler-writer.flag").unlink(missing_ok=True)
        else:
            cp=read(args.agent)
            if args.action in {"quota","failure"}:
                if args.session:cp["sessionId"]=str(args.session)
                retry(cp,args.action.upper(),args.reset)
            elif args.action=="reconcile":
                if busy():raise SystemExit("Active worker")
                cp.update(inFlight=False,lastCompletedAction="External coordinator reconciled interrupted artifacts")
            else:cp.update(lastSuccess=iso(now()),quotaStatus="AVAILABLE",nextRunTime=None,resetTime=None,retryCount=0,inFlight=False)
            write(args.agent,cp)
        if args.action in {"quota","failure","success"}:
            log(f"EXTERNAL_REPORT agent={args.agent} task={cp['taskId']} outcome={args.action} reset={cp['resetTime']} due={cp['nextRunTime']}")
        else:
            log(args.action.upper())
if __name__=="__main__":
    main()

