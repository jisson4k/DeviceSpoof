#!/system/bin/sh
# Mirage LKM control: load | unload | status | autoload-on | autoload-off | boot
MODDIR=${0%/*}
STATE=/data/adb/mirage_km
KO=$MODDIR/mirage_km.ko
CTL=/proc/mirage_km
WANT=5.10.240-DragonHeart
RELFILE=$STATE/true_release
mkdir -p $STATE
loaded() { grep -q '^mirage_km ' /proc/modules; }
# The module can spoof uname -r while it is loaded. Keep the real release that
# was found at install time (or on the first load, before any spoof is possible)
# and compare the kernel against that saved value.
want_release() {
  if [ -s "$RELFILE" ]; then
    cat "$RELFILE"
  else
    uname -r
  fi
}
case "$1" in
  load)
    if loaded; then echo "Already loaded"; exit 0; fi
    # not loaded -> uname -r cannot be spoofed, so the live value is the real one
    rel=$(uname -r)
    case "$rel" in $WANT*) [ -s "$RELFILE" ] || echo "$rel" > "$RELFILE" ;; *) echo "Kernel $rel is not $WANT, refusing to load"; exit 1;; esac
    # crash guard: if this marker survives a reboot, the last load crashed the phone
    touch $STATE/loading; sync
    if insmod "$KO"; then
      rm -f $STATE/loading
      echo "mirage_km loaded"
      echo "Write fake values, then switch on: echo 'model=Pixel 8; osrelease=5.10.240-DragonHeart-mirage; on' > $CTL"
    else
      rc=$?; rm -f $STATE/loading; echo "insmod failed ($rc). See: dmesg | grep -i mirage_km"; exit $rc
    fi ;;
  unload)
    # uses /proc/modules, not uname -r, so it works while release is spoofed
    loaded || { echo "Not loaded"; exit 0; }
    if rmmod mirage_km; then echo "mirage_km unloaded"
    else echo "rmmod failed. See: dmesg | grep -i mirage_km"; exit 1; fi ;;
  status)
    loaded && echo "mirage_km: loaded" || echo "mirage_km: not loaded"
    echo "saved kernel release: $(want_release)"
    echo "live uname -r: $(uname -r)"
    [ -r $CTL ] && cat $CTL
    [ -f $STATE/autoload ] && echo "boot auto-load: on" || echo "boot auto-load: off"
    [ -f $STATE/crashed ] && echo "WARNING: a previous load crashed the phone; auto-load was turned off" ;;
  autoload-on) touch $STATE/autoload; echo "boot auto-load: on" ;;
  autoload-off) rm -f $STATE/autoload; echo "boot auto-load: off" ;;
  boot)
    # the crash guard only looks at the marker file, never at uname -r
    if [ -f $STATE/loading ]; then
      # previous load never finished -> it crashed; disable auto-load for safety
      rm -f $STATE/loading $STATE/autoload; touch $STATE/crashed; exit 0
    fi
    [ -f $STATE/autoload ] && "$0" load >$STATE/boot.log 2>&1
    ;;
  *) echo "usage: ctl.sh load|unload|status|autoload-on|autoload-off"; exit 1 ;;
esac
