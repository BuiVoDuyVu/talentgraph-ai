# TG-011 v0.1.0 implementation checkpoint

2026-11-30 · BLOCKED · brief v1.0.0 · incremental cost USD 0.

Codex verified the TG-010 specification digest 88ef20bfb50185947c9422ed005386b9dd686b2c579849da520ddacda1f54813 against Antigravity’s Round 1 REVIEW_PASS and recorded delegated acceptance. Phase 1 is complete at 10/10 and 10/58 distinct project tasks. Owner approval covers the v0.2.0 visual design. TG10-L-001 remains advisory for TG-032/TG-033. The TG-011 brief and roadmap agree on M2.1 and local-only Git authorization.

The six foundation files are present. Immutable records have explicit byte-preservation attributes. The managed filesystem profile grants read access to F:\talentgraph-ai\.git. The shell helper also failed to start (Windows error 3). Workspace reads, document edits and local Python verification succeeded via Node. The repository does not exist. Commit 1 SHA is unavailable. Repository identity, main, ignore behavior, history scan, clean status, Commit 2 and READY_FOR_REVIEW remain pending.

## Artifact SHA-256

| File | SHA-256 |
|---|---|
| .gitignore | 73fd1aec72a4c414d4453cdfb4b3dfbd45b570bf495616e2fff8ee7c72456b0f |
| .gitattributes | 1830d773087aba4f4671a18e7c15ae62c6cbf0df8397466ece4a084d682f63d7 |
| .env.example | 8f727e06c749787ed96bd9905750c15f19a88d4fd675a6d4b4a24fb556974723 |
| README.md | 391d266cef4c690bb0ce5ac69128c50a7a22c2531fbd64599d7009c8cecc596b |
| CONTRIBUTING.md | 7b8c90b23108e0d7b5942f12aa1b63de917a46b0843e2b2d4fe47d514d763873 |
| AGENTS.md | 9a55d6edc1677fbf1c45da908a1c772545da7d3dcb31ef46ae20b39db1cb411c |

## Local reproduction

From the repository root run the following command.

```powershell
python docs/coordination/tasks/TG-011/verify.py
```

Observed stdout

```text
PASS upstream SHA-256 6/6
PASS local Markdown links and anchors 342
PASS historical ZIP and three extracted documents
PASS workspace credential-pattern scan, zero matches
PASS distinct accepted tasks 10/58
PASS mock defaults, empty provider key and placeholder credentials
```

Observed stderr (exit 1)

```text
BLOCKED repository missing; Git verification and review handoff pending
```

## NOT_VERIFIED

Runtime gates remain scheduled for Maven (TG-012), React/Vite (TG-013), PostgreSQL/Flyway (TG-014), Compose (TG-015) and CI (TG-017). Application scaling awaits runtime evidence.

## Giải thích phỏng vấn

1. **Vì sao cần .gitattributes trước commit đầu?** Git có thể chuẩn hóa CRLF thành LF khi staging. Với tài liệu đã nghiệm thu theo SHA-256, quy tắc -text giữ nguyên byte qua checkout.
2. **.gitignore bảo vệ secret đến đâu?** Nó lọc untracked files khi staging. Tệp đã tracked vẫn có thể chứa secret, nên phải kiểm tra staged diff và chạy secret scan.
3. **Vì sao đặt repo-local identity?** Commit lưu cả author và committer. Kiểm tra effective identity trước commit giúp phát hiện biến môi trường ghi đè user.email.
4. **Mock default và .env.example giúp gì?** Template công bố tên biến và placeholder. Paid dispatch mặc định tắt để kiểm thử local không phát sinh phí.
5. **Vì sao hạn chế reset --hard và force push?** Reset có thể làm mất thay đổi trong working tree. Force push có thể thay lịch sử mà reviewer đã đối chiếu. Commit sửa lỗi mới giữ được audit trail.
