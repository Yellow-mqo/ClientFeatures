#!/bin/sh
# 同梱の起動用JARからGradleを実行する。
HOUSOU_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd) || exit 1
if [ -n "$JAVA_HOME" ]; then
    HOUSOU_JAVA="$JAVA_HOME/bin/java"
else
    HOUSOU_JAVA=java
fi
exec "$HOUSOU_JAVA" -classpath "$HOUSOU_DIR/gradle/wrapper/gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain "$@"
