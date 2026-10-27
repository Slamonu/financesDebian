# FinancesDebian (My Wallet) — Domain Model

This folder holds the Domain-Driven Design (DDD) model for FinancesDebian. It describes **how the system should be understood and evolved**, not just how the code is written today.

> **The model is the target, not a snapshot.** Where today's code disagrees with it, the gap is listed in [deviations.md](deviations.md) and tracked as an issue on the project board. Don't "fix" the model so that it matches a deviation; fix the code, or change the model on purpose and record why.

## Documents

| Document | What it contains |
| --- | --- |
| [ubiquitous-language.md](ubiquitous-language.md) | Glossary: the terms used in code, UI, issues and conversation, with their code names and Portuguese UI labels |
| [domain-model.md](domain-model.md) | Subdomains, bounded contexts, context map, aggregates, entities, value objects, domain services, repositories and domain events |
| [invariants.md](invariants.md) | Every business rule that must always hold, with an ID, where it is enforced today and its status |
| [assumptions.md](assumptions.md) | What the model takes for granted (scope, currency, users, environment) and what would change if an assumption stops being true |
| [deviations.md](deviations.md) | Where the current implementation contradicts the model, how serious it is and which issue tracks it |

## Diagrams (PlantUML)

| File | Shows |
| --- | --- |
| [diagrams/context-map.puml](diagrams/context-map.puml) | Bounded contexts and the relationships between them |
| [diagrams/domain-model.puml](diagrams/domain-model.puml) | All aggregates, their roots, entities, value objects and references by ID |
| [diagrams/invoice-capture-model.puml](diagrams/invoice-capture-model.puml) | The Invoice Capture context's processing model (draft, evidence, validation, decision) |

The C4 architecture model that goes with this domain model is in [`../c4/`](../c4/README.md).

## Rendering the diagrams

The `.puml` files use only PlantUML's built-in standard library (`!include <C4/...>`), so they render offline:

- **IntelliJ IDEA**: install the *PlantUML Integration* plugin, then open a `.puml` file to see the preview.
- **VS Code**: *PlantUML* extension (jebbs.plantuml).
- **Command line**: `java -jar plantuml.jar -tsvg docs/domain/diagrams/*.puml docs/c4/*.puml`. Graphviz (`dot`) is needed for class and component layouts.

GitHub shows `.puml` files as source text; it doesn't render them.

## Status of this model

- **Version:** 1.0, written 2026-10-25 against local `main` at `48f38a4` (GitHub `main` was then at `d401701`, two commits behind).
- **Method:** the model was derived from the JPA entities, Flyway migrations V1–V8, application services, DTO validation, the invoice processing code and `docs/architecture.md`, then shaped into DDD building blocks.
- **Next review:** whenever a Flyway migration is added or a bounded context gets a new aggregate.
