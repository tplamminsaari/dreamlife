# AGENTS.md

Project-specific instructions for AI agents working on dreamlife.

## Task workflow

- Tasks in GitHub Projects with the label **`agent`** are ready for an agent to start working on. Pick up any open task carrying that label.
- Keep the task status in GitHub Projects up to date as you work (move it to in-progress when you start, done when finished).
- Do all work on a feature branch named `feature/<short task id>` (e.g. `feature/visionboard-canvas`). Push the branch to remote and open a pull request when the work is ready for review.

## Code review

- Review the branch changes before opening a pull request.
- The coder model for orchestrator sessions is chosen by the user per session; project config must not override it.

## Project overview

Dreamlife is an Android vision-board app (see `docs/CONCEPT.md` for the full concept). It has three top-level views: Visionboard, Journaling, and YouTube channels. Data is stored locally on the phone with export/import via Google Drive.
