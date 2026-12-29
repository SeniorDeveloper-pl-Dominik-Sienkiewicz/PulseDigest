# Documentation checklist

`ConfigurationDocsTest`, `CommentLanguageTest` and the link check cover part of this
([structural gates](testing.md#structural-gates)). The rest depends on you: check `README.md` and the documents below
before finishing any significant change.

A significant change is:

- a new module, port, adapter or bounded context;
- a new external dependency (database, API, library in `build.gradle.kts`);
- a new environment variable or setting in `application.yaml` or `.env.example`;
- a change to the pipeline (step order, a new boundary, anything in "How it works");
- new sections in the mail or a new output format;
- a new classpath file required at startup;
- a new GitHub Actions secret or workflow step;
- a change to setup or run commands (for example a new prerequisite such as Docker).

| Check | Where |
|---|---|
| Lead paragraph, badges (a new key dependency), Architecture diagrams, Integrations, Prerequisites, Build commands | [README.md](../../README.md) |
| "How it works" diagram and steps | [README.md](../../README.md#how-it-works), [how-it-works.md](../how-it-works.md) |
| Tech stack, setup steps, GitHub Actions secrets and variables | [running-locally.md](../running-locally.md) |
| `.env` keys | [.env.example](../../.env.example) |
| Configuration table | [configuration.md](../configuration.md) |
| Email anatomy, when the format changes | [digest-email.md](../digest-email.md) |

Do not leave it for later: a stale README is worse than none. If a change is purely internal (tests or refactoring with
no API, UX or setup impact), say so in the summary instead of changing README.
