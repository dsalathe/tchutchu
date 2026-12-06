#!/bin/bash
export SPRING_PROFILES_ACTIVE=prod
# Cloud Run gives 512 MiB by default; the JVM would otherwise cap the heap at 25% of it.
exec java -XX:MaxRAMPercentage=75 -jar "bin/tchutchu.jar"

