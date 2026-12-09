#!/system/bin/sh
echo "hold e $(cat /proc/uptime)"
input swipe 270 1634 270 1634 1500
sleep 1
echo "hold del $(cat /proc/uptime)"
input swipe 1000 1926 1000 1926 3000
sleep 1
