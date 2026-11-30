@echo off
rem Sets CP to the built host and apps. Used by start.bat and stop.bat
rem (they turn on delayed expansion before calling this).
set "CP=host\target\*;host\target\lib\*"
for /d %%a in (apps\*) do set "CP=!CP!;%%a\target\*;%%a\target\lib\*"
