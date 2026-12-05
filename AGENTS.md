# GYM MANAGEMENT — WORKSPACE RULES

## 1. PROJECT CONTEXT

Project: Gym Management System

Architecture:
- Backend: Java Spring Boot
- Frontend: Angular
- Database: Microsoft SQL Server
- Database migration: Flyway
- Backend testing: JUnit and existing test frameworks

Business scope:
- Single gym location, not a gym chain.
- User roles: ADMIN, MEMBER, TRAINER.
- Core modules include User, Employee, Member, Package, Membership, Payment, Booking, Check-in, Trainer and Statistics.

IMPORTANT:
- Treat the existing source code as the source of truth.
- Do not assume a feature exists merely because it is listed here.
- Inspect the actual implementation before changing business logic.
- Do not invent additional business requirements.

## 2. ARCHITECTURE PRESERVATION

- Preserve the existing Spring Boot and Angular architecture.
- Follow existing package and folder structures.
- Follow existing naming conventions.
- Reuse existing services, repositories, DTOs, entities and components.
- Maintain existing API contracts.
- Keep backend and frontend responsibilities separate.
- Do not introduce new architectural patterns without justification.
- Do not restructure the project for cosmetic reasons.

## 3. BUSINESS LOGIC PROTECTION

Business logic must be preserved across related modules.

### Membership
- Preserve membership lifecycle and status transitions.
- Ensure membership validity is handled consistently.
- Do not create duplicate active memberships unintentionally.
- Preserve membership-package relationships.

### Payment
- Preserve payment transaction integrity.
- Verify payment status before updating related business records.
- Handle webhook retries and duplicate notifications safely.
- Never treat an unverified payment notification as successful.
- Preserve consistency between payment and membership records.

### Booking
- Preserve booking status and scheduling rules.
- Prevent conflicting bookings according to existing business rules.
- Respect trainer and member relationships.

### Check-in
- Validate membership eligibility before check-in according to existing rules.
- Preserve check-in history.
- Prevent invalid or duplicate check-ins where applicable.

### Authentication and Authorization
- Preserve ADMIN, MEMBER and TRAINER permissions.
- Never bypass existing authentication or authorization.
- Do not expose protected information to unauthorized roles.

IMPORTANT:
The rules above describe business invariants to protect, not permission to add new features. Always verify actual project requirements and implementation first.

## 4. BACKEND RULES

When working on Spring Boot:

- Follow existing layered architecture.
- Keep Controller, Service and Repository responsibilities separate.
- Reuse existing DTOs and validation mechanisms.
- Use transactions where business consistency requires them.
- Handle exceptions consistently.
- Avoid business logic inside controllers.
- Avoid duplicate service methods.
- Do not introduce unnecessary dependencies.
- Preserve existing response formats.

Before changing an entity, inspect its relationships and database impact.

## 5. FRONTEND RULES

When working on Angular:

- Follow the existing component and service structure.
- Reuse existing shared components.
- Reuse existing API services.
- Follow current routing and authentication guards.
- Preserve role-based access.
- Maintain existing UI conventions.
- Handle loading, error and empty states.
- Avoid duplicated API calls and business logic.
- Do not redesign unrelated screens.
- Do not introduce unnecessary libraries.

## 6. DATABASE AND FLYWAY RULES

- SQL Server is the database source.
- Inspect existing schema and migration history before changes.
- Use existing Flyway conventions.
- Never modify an already-applied migration casually.
- Prefer new migration scripts for schema changes.
- Avoid destructive operations.
- Preserve existing data and foreign-key relationships.
- Check entity, DTO and database consistency.
- Never drop or recreate production data without explicit permission.

## 7. PAYMENT INTEGRATION SAFETY

For VietQR, SePay and payment integrations:

- Verify webhook authentication according to provider documentation.
- Validate transaction amount and transaction reference.
- Handle duplicate webhook deliveries idempotently.
- Do not trust client-side payment status.
- Do not activate memberships based solely on frontend confirmation.
- Preserve transaction logs and error information.
- Never hardcode API secrets or credentials.
- Do not change provider integration contracts without permission.

## 8. TESTING STRATEGY

- Inspect existing tests before creating new ones.
- Reuse current test conventions.
- Prioritize tests for modified business logic.
- Test important success and failure scenarios.
- Test related module interactions when necessary.
- Do not modify assertions merely to make tests pass.
- Do not claim successful testing without execution.
- Run broader regression tests when a change has cross-module impact.

## 9. CHANGE CONTROL

Before modifying code:

1. Identify the requested feature or bug.
2. Identify affected modules.
3. Inspect relevant implementation and tests.
4. Determine dependencies and business impact.
5. Apply the smallest correct change.

After modifying code:

1. Inspect Git diff.
2. Check for unrelated modifications.
3. Run relevant tests.
4. Report actual results.

Do not commit, push, switch branches or discard changes without explicit user instructions.

## 10. PROJECT-SPECIFIC TOKEN EFFICIENCY

- Do not repeatedly analyze the entire Gym Management project.
- Do not reread unchanged files without a reason.
- Do not print entire source files or large logs.
- Inspect only relevant classes, methods and dependencies.
- Do not generate duplicate documentation.
- Do not generate unnecessary test classes.
- Do not repeat architecture descriptions.
- Do not provide multiple implementation approaches unless requested.
- Keep progress reports concise.
- Reuse reliable findings from the current conversation.

## 11. DEVELOPMENT PRIORITY

Always prioritize in this order:

1. Correct business behavior.
2. Data integrity.
3. Security and authorization.
4. Existing architecture compatibility.
5. Code maintainability.
6. Performance optimization when necessary.
7. UI consistency.

Do not sacrifice business correctness for cosmetic improvements.

## 12. FINAL RULE

For every task:

- Understand the actual requirement.
- Preserve existing business behavior.
- Investigate before changing.
- Implement only what is requested.
- Avoid unrelated modifications.
- Test what was changed.
- Report facts, not assumptions.

The goal is to maintain a stable, consistent and production-quality Gym Management System without unnecessary code, unnecessary refactoring or wasted context.
## ENVIRONMENT AND TESTING CONSTRAINTS

- Inspect the actual development environment before running tests.
- Respect the Java version required by the project.
- Use the project's existing Maven wrapper and configured JAVA_HOME.
- Do not modify system environment variables without permission.
- Do not install or upgrade dependencies without permission.
- Do not assume SQL Server is running.
- Verify database connectivity before database integration tests.
- Respect existing test exclusions.
- Do not remove test exclusions merely to force tests to run.
- If frontend tests are missing, report the limitation.
- Add tests only when required by the requested task.
- Never claim unexecuted tests passed.
## TESTING POLICY

- Every new business feature must have appropriate test coverage.
- Every bug fix must include a regression test when technically feasible.
- Update existing tests when modifying existing behavior.
- Do not create unnecessary test files or duplicate existing test cases.
- Prefer testing the smallest relevant scope first.
- Add unit tests for business logic and validation rules.
- Add integration/API tests for database operations, transactions, permissions, and API behavior when appropriate.
- Add frontend tests for important UI behavior when appropriate.
- Run relevant tests after implementation.
- Run regression tests for directly affected modules.
- Do not run the entire test suite unless the change has broad impact or the user requests it.
- Never claim tests passed if they were not executed.
- Report passed, failed, skipped, and unexecuted tests separately.
- If a test cannot be added or executed, explain why and identify the remaining risk.