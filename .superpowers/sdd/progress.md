# SDD Progress Ledger — feature/jwt-auth

Plan: docs/plans/2026-12-01-jwt-auth.md
Baseline commit: 479e3ec (wallet + auth modules, suite green at 22 tests)
Model constraint: ALL subagents use glm-5p3-flash-high only (user directive).

Minor findings carried for final review:
- Task 1: minor cosmetics (indentation)
- Task 2: 4 minor cosmetic findings (continuation indent, fully-qualified names, report wording)
- Plan-file corrections made during Task 2 (6) and Task 4 (JwtDecoder built from property,
  not JwtService bean — slice-context constraint) are already mirrored in the plan file.

## Tasks
- Task 1: complete (commits 479e3ec..7534fb9, review clean — Spec ✅, Approved)
  - Note: SecurityConfig implements WebMvcConfigurer (no-op) so @WebMvcTest slices scan it;
    after Task 5, slice tests must use security post-processors (jwt()).
- Task 2: complete (commits 7534fb9..fc1cfbe, review clean — Spec ✅, Approved)
- Task 3: complete (commits fc1cfbe..04d9736, review clean — Spec ✅, Approved)
  - Benign deviations: red step was Mockito NPE (not compile error); commit cmd adapted to PS.
