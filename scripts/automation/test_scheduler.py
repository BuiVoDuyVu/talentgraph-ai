"""Offline regression checks for scheduler gates. No agent or real task is launched."""
import contextlib
import datetime as dt
import importlib.util
import json
import re
from pathlib import Path
import tempfile
from unittest.mock import patch

entry=Path(__file__).with_name("orchestrator.py")
spec=importlib.util.spec_from_file_location("dispatcher",entry)
o=importlib.util.module_from_spec(spec)
spec.loader.exec_module(o)
assert re.search(o.EXEC_TOKEN, 'codex.exe exec --json')
assert re.search(o.EXEC_TOKEN, 'node.exe codex.js exec')
assert not re.search(o.EXEC_TOKEN, 'codex.exe exec-server')
with patch.object(o.subprocess, "run") as probe:
    probe.return_value.returncode = 0
    probe.return_value.stdout = "0"
    assert not o.busy()
    assert f"-match '{o.EXEC_TOKEN}'" in probe.call_args.args[0][-1]
local = dt.datetime(2026, 11, 30, 21, 0).astimezone()
for message, expected in [
    ("10:19 PM", dt.datetime(2026, 11, 30, 22, 19)),
    ("9:00 PM", dt.datetime(2026, 12, 1, 21)),
    ("12:01 AM", dt.datetime(2026, 12, 1, 0, 1)),
    ("12:00 PM", dt.datetime(2026, 12, 1, 12)),
]:
    assert o.detect(f"Usage limit; try again at {message}.", local) == ("QUOTA", o.iso(expected.astimezone(o.UTC)))
with tempfile.TemporaryDirectory() as tmp:
    root=Path(tmp)
    co=root/"docs/coordination"
    folder=co/"tasks/TG-012"
    folder.mkdir(parents=True)
    (folder/"TASK-BRIEF.md").write_text("Synthetic scheduler test",encoding="utf8")
    def board(last=False):
        data=[]
        for i in range(1,59):
            state="ACCEPTED" if i<12 or (last and i<58) else "PLANNED"
            if i==12 and not last:state="IN_PROGRESS"
            if i==58 and last:state="READY_FOR_FINAL_ACCEPTANCE"
            data.append(f"| M2.1 | TG-{i:03} | Example | {state} |")
        (root/"docs/TASK-BOARD.md").write_text("\n".join(data),encoding="utf8")
    board()
    (co/"WORKFLOW-STATUS.md").write_text("TG-012 v0.1.0 IMPLEMENTING",encoding="utf8")
    with patch.multiple(o,ROOT=root,COORD=co,DATA=co/"automation"),patch.object(o,"busy",return_value=False),patch.object(o,"observe_host",return_value="ONLINE") as network,patch.object(o,"taskctl",return_value=0) as ctl,patch.object(o,"run_codex") as cli:
        o.init()
        assert o.tick()=="EXTERNAL_WRITER"
        (o.DATA/"scheduler-writer.flag").touch()
        with o.lock("writer") as acquired:
            assert acquired and o.tick()=="BUSY"
        (o.DATA/"pause.flag").touch()
        assert o.tick()=="PAUSED"
        (o.DATA/"pause.flag").unlink()
        (o.DATA/"stop.flag").touch()
        assert o.tick()=="STOPPED"
        (o.DATA/"stop.flag").unlink()
        for unavailable in ("OFFLINE","HOST_STATUS_UNKNOWN"):
            network.return_value=unavailable
            assert o.tick()==unavailable
            assert o.read("codex")["retryCount"]==0
        network.return_value="ONLINE"
        with patch.object(o,"busy",return_value=True):assert o.tick()=="EXISTING_CLI"
        cli.assert_not_called()
        reset=o.now()+dt.timedelta(minutes=40)
        cli.return_value=False,"QUOTA",o.iso(reset)
        assert o.tick()=="QUOTA"
        cp=o.read("codex")
        assert o.timed(cp["nextRunTime"])==o.timed(o.iso(reset))+dt.timedelta(minutes=5)
        assert o.read("antigravity")["quotaStatus"]=="UNKNOWN" and o.tick()=="BACKOFF"
        # Re-open checkpoints as a restarted process would, with an overdue timestamp.
        cp["nextRunTime"]=o.iso(o.now()-dt.timedelta(minutes=3))
        o.write("codex",cp)
        cli.return_value=False,"AGENT_FAILURE",None
        assert o.tick()=="AGENT_FAILURE" and o.tick()=="BACKOFF"
        cp=o.read("codex");cp.update(inFlight=True,nextRunTime=None)
        o.write("codex",cp)
        assert o.tick()=="RECONCILE_INTERRUPTED_RUN"
        cp["inFlight"]=False;o.write("codex",cp)
        cli.return_value=True,"COMPLETED",None
        assert o.tick()=="COMPLETED" and o.tick()=="ALREADY_PROCESSED"
        assert cli.call_count==3
        cp=o.read("codex")
        at=o.now().replace(microsecond=0)
        for minutes in (30, 60, 120, 240, 360):
            o.retry(cp,"QUOTA",at=at)
            assert o.timed(cp["nextRunTime"]) == at+dt.timedelta(minutes=minutes)
        cp.update(nextRunTime=None,completedKey=None)
        o.write("codex",cp)
        cli.return_value=False,"QUOTA",None
        assert o.tick()=="MAX_RETRIES_EXCEEDED"
        assert o.read("codex")["nextRunTime"] is None
        assert o.read("codex")["retryCount"]==6
        assert o.tick()=="MAX_RETRIES_EXCEEDED" and cli.call_count==4
        board(last=True)
        assert o.tick()=="FINAL_STOP" and o.flags()=="STOPPED"
        ctl.assert_called_once_with("/Disable")
        assert cli.call_count==4
        assert o.detect('rate_limit resets_at: 2026-12-01T01:00:00Z')==("QUOTA","2026-12-01T01:00:00Z")
print("PASS isolated checkpoint recovery, mutex exclusion, external writer, pause/resume, stop, quota reset+5, standalone exec, local AM/PM rollover, 30-360 minute backoff and six-failure fence, agent failure, overdue dispatch, crash fence, successful-key dedup and TG-058 stop")

