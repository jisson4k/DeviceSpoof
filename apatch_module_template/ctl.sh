#!/system/bin/sh
# Mirage LKM control: load | unload | status | autoload-on | autoload-off | boot
MODDIR=${0%/*}
STATE=/data/adb/mirage_km
KO=$MODDIR/mirage_km.ko
CTL=/proc/mirage_km
mkdir -p $STATE
loaded() { grep -q '^mirage_km ' /proc/modules; }
want="5.10.240-DragonHeart"
case "$1" in
  load)
    if loaded; then echo "Already loaded"; exit 0; fi
    rel=$(uname -r)
    case "$rel" in $want*) ;; *) echo "Kernel $rel is not $want, refusing to load"; exit 1;; esac
    # crash guard: if this marker survives a reboot, the last load crashed the phone
    touch $STATE/loading; sync
    if insmod "$KO"; then
      rm -f $STATE/loading
      echo "mirage_km loaded"
      echo "Write fake values, then switch on: echo 'model=Pixel 8;on' > $CTL"
    else
      rc=$?; rm -f $STATE/loading; echo "insmod failed ($rc). See: dmesg | grep -i mirage_km"; exit $rc
    fi ;;
  unload)
    loaded || { echo "Not loaded"; exit 0; }
    if rmmod mirage_km; then echo "mirage_km unloaded"
    else echo "rmmod failed. See: dmesg | grep -i mirage_km"; exit 1; fi ;;
  status)
    loaded && echo "mirage_km: loaded" || echo "mirage_km: not loaded"
    [ -r $CTL ] && cat $CTL
    [ -f $STATE/autoload ] && echo "boot auto-load: on" || echo "boot auto-load: off"
    [ -f $STATE/crashed ] && echo "WARNING: a previous load crashed the phone; auto-load was turned off" ;;
  autoload-on) touch $STATE/autoload; echo "boot auto-load: on" ;;
  autoload-off) rm -f $STATE/autoload; echo "boot auto-load: off" ;;
  boot)
    if [ -f $STATE/loading ]; then
      # previous load never finished -> it crashed; disable auto-load for safety
      rm -f $STATE/loading $STATE/autoload; touch $STATE/crashed; exit 0
    fi
    [ -f $STATE/autoload ] && "$0" load >$STATE/boot.log 2>&1
    ;;
  *) echo "usage: ctl.sh load|unload|status|autoload-on|autoload-off"; exit 1 ;;
esac
