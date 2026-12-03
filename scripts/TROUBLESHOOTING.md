# Timetia troubleshooting

All commands are PowerShell, run from the repository root with Docker Desktop running. For the normal start-up and the demo
accounts see [PRESENT.md](PRESENT.md).

## Clean start (fixes most problems)

**This deletes all local Timetia data** (database and Keycloak users). `.env` is kept.

```powershell
pnpm reset                                   # removes the containers and data, starts the infrastructure again
docker wait kibootia-keycloak-config         # must print 0
$env:COMPOSE_PROFILES = 'observability,files,apps'
docker compose up -d --wait backend frontend # runs the apps in containers, from the images already built
pnpm seed                                    # about 3 minutes
```

Then open <http://localhost:3470>.

`pnpm reset` removes the two app containers too, so the apps must be started again after it.

## Two ways to run the apps (use one, not both)

| | In containers | On the host |
| --- | --- | --- |
| Start | the two lines above, or `pnpm apps:up` after a code change (it rebuilds) | `pnpm infra:up`, then `pnpm dev` |
| Stop | `pnpm apps:down` | `Ctrl+C` |
| Keeps running after the terminal closes | yes | no |
| Picks up code changes | only after a rebuild | yes |
| Swagger UI on port 8090 | not reachable | <http://localhost:8090/actuator/swagger-ui> |

Both use ports 3470 and 8080. Run `pnpm apps:down` before `pnpm dev`.

To stop everything and keep the data: `pnpm apps:down`, then `pnpm infra:down`.

## First checks

```powershell
docker ps -a --filter name=kibootia          # all "Up", except keycloak-config: "Exited (0)"
docker logs kibootia-backend --tail 50       # apps in containers; with `pnpm dev`, read that terminal
docker logs kibootia-frontend --tail 50
```

## Problems and fixes

| What you see | Cause | Fix |
| --- | --- | --- |
| The page does not load at all | The apps are not running (`pnpm infra:up` starts only the infrastructure) | Start the apps, one of the two ways above |
| Port 8080 shows an error or `401` in the browser | 8080 is only the API | Open <http://localhost:3470> |
| `ECONNREFUSED 127.0.0.1:8080` or "API upstream unreachable" | The web app is up but the backend is not, or not yet | Wait for `Started BackendApplication`; if it never appears, read the backend log |
| `port is already allocated` or `address already in use` | `pnpm dev` and the app containers are both running, or another program holds the port | Stop one of them. `netstat -ano \| findstr :3470` gives the process ID |
| `container name "/kibootia-xxx" is already in use` | A stopped old container holds the name | `docker rm kibootia-xxx` (stopped containers only), then start again |
| `kibootia-keycloak-config` is `Exited (1)`, log mentions `registry.opentofu.org` and a timeout | Slow network during the realm setup | `docker start -a kibootia-keycloak-config` until it ends with `Apply complete` |
| Backend says `Access denied for user 'kibootia_app'` | The database volume was made with a different `.env` | Clean start |
| Containers were deleted in Docker Desktop | Deleting containers leaves the data volumes | `pnpm infra:up`, then start the apps. For empty data, do a clean start |
| `pnpm seed` says `Keycloak admin sign-in failed` | The stack is not up | Start it, then run `pnpm seed` again |
| `pnpm seed` says `The college already exists` | The data is already seeded | Nothing to do. For fresh data, do a clean start |
| `pnpm seed` failed part way | A rerun skips what exists, so some sample tickets can be missing | Fix the cause, then do a clean start |
| `pnpm seed` fails with `GET /api/v1/users ... 403` | Old bug in `scripts/seed.mjs`: a teacher account called an admin-only endpoint | Fixed: the script now asks the ticket for its reviewers. Do a clean start |
| `pnpm seed` says a browser executable does not exist | Playwright's browser is not installed | `pnpm --filter kibootia-frontend exec playwright install chromium` |
| PowerShell prints a red `NativeCommandError` when output is redirected to a file | PowerShell 5.1 treats any text on stderr as an error | Check `$LASTEXITCODE`: `0` means it worked |
| Signed out, or errors, in a browser that was open before a reset | The browser holds a session for the old data | Sign out, or clear the cookies for `localhost`, and sign in again |
| Signing in as a second user shows the first one | One browser window shares one session | Use a private window |
| `Tickets` is empty for `demo-admin` | The "Mine" tab shows only your own tickets | Open **To review** |
| The sample changes are not on this week's timetable | The seed puts them on upcoming lectures | Press **Next** on the Timetable page |
| The timetable is empty in later weeks | The seeded term is 4 weeks, from the Monday of the week you seeded | Clean start |
| A build, test run or container is killed, or everything is very slow | Not enough free RAM (about 5 GB is needed to build) | Close heavy programs. Start from existing images instead of `pnpm apps:up` |

## Looking at the data

- Adminer: <http://localhost:8081>. System MySQL, server `mysql`, user `kibootia_app`, database `kibootia`, password
  `MYSQL_PASSWORD` from `.env`.
- Useful tables: `lecture_occurrence`, `timetable_change_ticket`, `ticket_review`, `issue`, `notification`, `user_profile`.
- Emails: <http://localhost:8025>.
- Demo passwords: `Select-String -Path .env -Pattern 'DEMO_(USER|ADMIN)_PASSWORD'`
