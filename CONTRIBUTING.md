# Contributing locally

Start with [AGENTS.md](AGENTS.md) and the current Antigravity brief. Keep main local. After the TG-011 foundation commits, use feature/TG-NNN-<slug> branches for task work. Use Conventional Commits such as feat(TG-NNN):, fix(TG-NNN):, docs(TG-NNN): and chore(TG-NNN): followed by a short description.

Before each commit inspect the staged diff, scan for secrets and unexpected email addresses, and verify both git var GIT_AUTHOR_IDENT and git var GIT_COMMITTER_IDENT resolve to TalentGraph AI Local <demo@example.invalid>. Configure identity only at repository scope. Verify git remote -v is empty. Keep actual .env files and keys outside the index. Use synthetic fixtures and mock AI.

Never use reset --hard, clean -fd, force push or branch deletion without explicit owner approval. Remote configuration, push, publication, merge and deployment require owner approval. TG-011 authorizes two local main commits only.

Run the task verification gates, record actual commands and outcomes, then submit to Antigravity. Delegated technical acceptance requires independent REVIEW_PASS and all applicable gates. The owner retains final acceptance at TG-058.

## Source formatting

From `frontend/`, run `npm ci`, then `npm run format` to apply Prettier or `npm run format:check` to check the change. The gate covers Java and frontend source added or modified since the accepted TG-025 baseline, including local untracked source. CI uses the same lockfile and formatter.
