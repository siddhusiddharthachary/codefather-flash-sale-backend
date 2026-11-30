#!/usr/bin/env bash
set -euo pipefail

./mvnw --batch-mode --no-transfer-progress verify

printf '\nFoundation verification passed:\n'
printf -- '- Maven build completed\n'
printf -- '- Spring application context started\n'
printf -- '- PostgreSQL Testcontainer started\n'
printf -- '- Flyway migration created and seeded app_metadata\n'
