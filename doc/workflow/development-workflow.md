# Development workflow

## Container start

1. Run the repository bootstrap commands from `AGENTS.md`.
2. Confirm branch, remotes, Java, Maven, and working tree state.
3. Read `AGENTS.md`, `doc/PLAN.md`, and the selected phase required reading.
4. Inspect required implementation/test/migration files before editing.

## Branching and scope

- Work one selected phase and one selected slice at a time.
- If starting from `main`, create a focused `codex/<phase>-<slice>-<description>` branch.
- If a remote is unavailable in the container, record that limitation in the plan and PR notes and proceed from the provided current branch only when the working tree is clean.
- Never discard unexplained user work.

## Validation

- Establish a baseline before code phases, normally `mvn -DskipTests compile`.
- Run focused tests while developing.
- Before handoff, run `mvn clean verify` unless dependency/network limitations prevent Maven resolution.
- Run `git diff --check` and inspect the final diff.
- For documentation-only P00 changes, verify Markdown links/paths by script or targeted shell checks.

## Maven settings in Eclipse and on the command line

Maven uses its usual user settings and local repository. Set any company or
machine-specific proxy and mirror in your Maven user settings. The repository's
`.mvn/settings.xml` is also safe to select explicitly in an IDE. After pulling
this change in Eclipse, use **Maven → Update Project** to refresh dependencies.
If Eclipse still reports `No such host is known (proxy)`, check the settings
path and mirror in **Preferences → Maven → User Settings**. The report-indexing
goal requires the project's dependencies to resolve before it starts.

## Flyway baselines

`B92__schema_baseline.sql` contains the schema and built-in seed rows through
V92. A new application database applies B92 followed by V93–V97. Maven tests
that start the current application schema use this same path. Upgrades keep
their existing Flyway history and apply the pending versioned migrations.
Historical migration tests use `classpath:db/migration` alone to build the
exact older schema they exercise. Keep the original versioned files and any
previously released baseline files available for validation.

To derive a future baseline, migrate a disposable empty H2 database to the
chosen version using only `db/migration`, then use H2 `SCRIPT NODATA` for
the schema. Exclude Flyway's history and database user and settings statements.
Carry over only the built-in seed rows and preserve the accounting triggers.
Compare the resulting fresh and upgraded schemas and verify that the recent
versioned files run on both paths.

## Pull request handoff

Every implementation run should leave:

- selected phase/slice;
- branch;
- PR identifier or local PR placeholder when no remote exists;
- head commit;
- completed and remaining work;
- validation results and known failures;
- next exact action.

After creating or updating a PR version, run Maven tests again and report results. Perform a code review, report issues found, and offer to fix review or test issues.
