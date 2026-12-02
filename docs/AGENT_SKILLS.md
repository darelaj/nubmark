# Agent skills

The repository contains the same skill folders in `.agents/skills/` for Codex and
compatible agents and in `.claude/skills/` for Claude Code. Open a new session
from the repository root to pick up the skills. For agents with a different
discovery path, import the folder or ask the agent to read its `SKILL.md` under
`.agents/skills/` and follow its relative references.

| Skill | When to use |
|---|---|
| `karpathy-guidelines` | Plan focused changes and define how to verify them. |
| `ponytail` | Find the simplest implementation that meets the requirements. |
| `nubmark-android-compose` | Build and review Nubmark screens, navigation, state, and local data flows. |
| `jetpack-compose-performance` | Diagnose recomposition and rendering costs. |
| `edge-to-edge` | Handle system bars, keyboard, and window insets. |
| `testing-setup` | Set up Android, Compose, or Hilt tests. |

Project requirements in [AGENTS.md](../AGENTS.md), [PLAN.md](PLAN.md), and
[DESIGN.md](DESIGN.md) govern the work. Treat upstream examples as guidance
and check their dependencies and scope against the current project.

Update the canonical copy under `.agents/skills/` first, then mirror the
whole changed skill folder under `.claude/skills/`. Both paths use ordinary
files so Windows clones can discover them without symlink configuration.

## Sources

- Android skills and references (Apache-2.0) come from [android/skills at 7f7b217](https://github.com/android/skills/tree/7f7b21730a605d112ca9f79b6e40105ce7b670ee). [License](licenses/android-skills.txt).
- Karpathy Guidelines (MIT in the skill metadata) uses the existing local snapshot from [multica-ai/andrej-karpathy-skills](https://github.com/multica-ai/andrej-karpathy-skills/tree/main/skills/karpathy-guidelines).
- Ponytail (MIT) uses the existing local snapshot from [DietrichGebert/ponytail](https://github.com/DietrichGebert/ponytail/tree/main/skills/ponytail). [License](licenses/ponytail.txt).
- Nubmark's Android Compose skill is maintained in this repository.
