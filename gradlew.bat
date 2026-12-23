@echo off
setlocal
if defined JAVA_HOME (
    set "HOUSOU_JAVA=%JAVA_HOME%\bin\java.exe"
) else (
    set "HOUSOU_JAVA=java.exe"
)
"%HOUSOU_JAVA%" -classpath "%~dp0gradle\wrapper\gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain %*
exit /b %ERRORLEVEL%
