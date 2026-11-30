# TalentGraph AI

A synthetic-data recruitment portfolio with explainable AI search. Phase 1 is complete (10/10). Phase 2 repository foundation is in progress. See the [current handoff](docs/coordination/WORKFLOW-STATUS.md).

## Engineering entry points

The docs/ directory contains the approved specifications.

- [PRD](docs/product/PRD.md)
- [SRS](docs/requirements/SRS.md)
- [SYSTEM-ARCHITECTURE](docs/architecture/SYSTEM-ARCHITECTURE.md)
- [DATABASE-DESIGN](docs/architecture/DATABASE-DESIGN.md)
- [API-CONTRACT](docs/api/API-CONTRACT.md)
- [AI-PIPELINE-DESIGN](docs/architecture/AI-PIPELINE-DESIGN.md)
- [SECURITY-PRIVACY-DESIGN](docs/security/SECURITY-PRIVACY-DESIGN.md)
- [ADRS](docs/architecture/ADRS.md)
- [UI-UX-SPEC](docs/design/UI-UX-SPEC.md)

The [host inventory](docs/PROJECT-CONTEXT.md) records Java 21 through JAVA_HOME, Maven, Node.js and Git. On Windows use mvn.cmd and npm.cmd. The planned backend/ (TG-012), frontend/ (TG-013) and infra/ Docker Compose setup (TG-015) await implementation.

Use synthetic fixtures exclusively. AI defaults to mock with paid dispatch disabled. The lifetime ceiling is USD 10.000000 and each paid use requires separate written approval. See the [budget policy](docs/product/BUDGET-POLICY.md) and [contribution workflow](CONTRIBUTING.md).
