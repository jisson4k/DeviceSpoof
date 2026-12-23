#!/system/bin/sh
MODDIR=${0%/*}
# wait for boot to finish so a crash never interrupts early boot
until [ "$(getprop sys.boot_completed)" = "1" ]; do sleep 2; done
sleep 5
sh "$MODDIR/ctl.sh" boot
