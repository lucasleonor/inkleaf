# Review stop points: PRs gate all further work

## Rule

- Implementation works in **stop points**. Each stop point ends with a pushed PR; the
  agent then **stops and waits for the user's review** before starting anything else —
  including the next task, even if it is already dispatched-ready.
- The stop points and the task order are defined in `tasks/*.md` and confirmed by the user;
  the agent never reorders them unilaterally.
- Never leave uncommitted work across a stop point; WIP that must be kept is stashed with a
  clear message and reported.

## Why

Work was once started on the next task (dialog implementation) while the previous PR was
still under review, producing unreviewed WIP. Review gates exist so the user controls what
lands.
