#!/system/bin/sh
echo "hold e $(cat /proc/uptime)"
input swipe 271 1556 271 1556 1500
sleep 1
echo "hold del $(cat /proc/uptime)"
input swipe 993 1891 993 1891 3000
sleep 1
