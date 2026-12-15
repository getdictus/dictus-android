# Space bar at (570, 2070), 287..855 wide. A digit (step number) marks the cursor after each step.
m() { input keyevent KEYCODE_$1; }
sleep 1.5
# A: still press, 320 ms
input swipe 570 2070 570 2070 320; sleep 1; m 1; sleep 1.5
# B: still press, 420 ms
input swipe 570 2070 570 2070 420; sleep 1; m 2; sleep 1.5
# C: quick drag, 500 px left in 600 ms from touch-down
input swipe 800 2070 300 2070 600; sleep 1; m 3; sleep 1.5
sleep 1
