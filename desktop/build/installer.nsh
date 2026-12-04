!macro customHeader
  !ifdef BUILD_UNINSTALLER
    VIAddVersionKey /LANG=1033 "OriginalFilename" "Uninstall.exe"
  !else
    VIAddVersionKey /LANG=1033 "OriginalFilename" "jianqiao-desktop.exe"
  !endif
!macroend

!macro customInstall
  nsExec::ExecToLog 'icacls "$INSTDIR" /grant *S-1-15-2-1:(OI)(CI)(RX) /T /C /Q'
!macroend
