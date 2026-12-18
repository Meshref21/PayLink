# Deployment, Health Check and Rollback

Phase-2 requirement (brief section 4, item 6): the pipeline deploys the full stack
locally on every push to `main`, runs a health check, and documents a rollback step.

## Local deployment (compose on the team laptop)

The `deploy` job in `.github/workflows/ci.yml` runs on a **self-hosted runner**
(label `paylink`) registered on the machine that runs Docker. On every push to
`main` — after the build/test/image job is green — it:

1. checks out the commit that passed CI,
2. runs `docker compose up -d --build` (app + database + mock billers),
3. polls the health endpoint until the stack reports healthy (max 150 s).

**Health check:** `GET http://localhost:8081/actuator/health` must return
`{"status":"UP"}` — the job fails otherwise, so a broken `main` is visible
immediately in the Actions run.

## Rollback (documented escape hatch)

If a deployment is broken, the runner redeploys the **previous commit**
(`github.event.before`) and re-checks health:

```
docker compose down
git checkout <previous-commit-sha>
docker compose up -d --build
curl -fsS http://localhost:8081/actuator/health | grep -q '"UP"'
```

Manual rollback on the laptop is the same two commands. Because the database
runs on a Docker volume, rollbacks never lose data — only the application image
changes.

## Registration one-time setup

```bash
# on the team laptop, inside the repo settings on GitHub:
# Settings → Actions → Runners → New self-hosted runner (label: paylink)
```

---

# Deployment comparison (one page)

| Aspect | Local compose (chosen) | Virtual machine (e.g. Hetzner/AWS EC2) | Managed container service (e.g. Cloud Run / ECS) |
|---|---|---|---|
| **Cost/month (demo scale)** | ~0 EGP — team laptop | ~80–200 EGP (small VM always on) | ~pay-per-use; a few 100 EGP at low traffic, scales to 0 |
| **Setup effort** | Lowest — one YAML, already in the repo | Medium — VM provisioning, SSH, Docker install, TLS | Medium-low — push image, configure port/health check |
| **Scaling** | None — one laptop, one stack | Manual (bigger VM) or basic auto-scaling group | Automatic per-request/per-instance scaling |
| **Availability** | Laptop-dependent (off/sleep = down) | VM uptime (~99.5% with retries) | Highest (~99.9%+, multi-zone) |
| **Data** | Docker volume on laptop — backup is manual | Attached disk, snapshot backups | Managed database (backups, PITR built in) |
| **Ops risk** | Accidental shutdown; VPN/firewall for graders | Patching, security groups, expiring certificates | Least control over environment, vendor lock-in |
| **Suitability for the brief** | ✅ required deliverable, zero cost, graders can reproduce with two commands | Good "next step" story: same images, one VM runs compose | The "later" story: matches the event-driven extraction path (ADR-0003) |

**Conclusion:** local compose is the right choice for the course (free, reproducible,
the graders re-run it). A small VM is the natural first production step — the same
compose file works with a domain and TLS. A managed container service is the target
once the notification and reconciliation modules are extracted onto a broker
(ADR-0003), because per-service scaling and managed databases match that shape.
