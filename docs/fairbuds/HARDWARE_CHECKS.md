# Fairbuds hardware checks

These checks use PairFree's Device and Sound tabs. Record the model, firmware, and result of each action.
The Device tab's **Copy device report** includes firmware, battery and the EQ state PairFree can read.
Send only the report and the observations for
the earbuds under test.

## Original Fairbuds, revision 1.1 and both XL generations

1. Close the Fairbuds app, connect both earbuds or the headphones to PairFree, then copy the device report.
   Keep the current EQ preset or save its curve before changing it.
2. In Sound, select a recognizable factory preset. Create a temporary custom curve and lower one middle
   band by 6 dB so the change can be heard at the same playback volume. Record the selected band and gain.
3. Switch between the preset and the custom curve while playing the same passage. Keep fit and ANC mode
   fixed. An acoustic fixture, if available, can compare the frequency response with the gain at 0 and −6 dB.
4. Leave the custom curve selected. Disconnect and reconnect the earbuds, then listen again. On firmware 6.5
   the displayed curve comes from this phone's last setting. Compare the sound to check what the buds retained.
   On 6.6 or XL, confirm the gain shown after reconnect and copy another device report.
5. Restore the original preset or curve.

On XL, check whether a single joystick press ends an active test call. If the call continues, try the
two-second hold described in the app and record the result and firmware.

For an original Fairbuds reporting a version below 6.5, copy the initial device report with the firmware shown.
If the vendor app on that setup can apply EQ, record its app version, preset labels, available band centers
and the result of changing one band. A signed app archive from the corresponding release or a device-specific
recording of that EQ exchange can establish which write format the version uses.

## Switches read from the firmware

- Original Fairbuds 6.5: set each noise mode and listen; turn wear detection off, take a bud out and see that music goes on; start and stop find my earbuds. Report which did what.
- XL: whether the indicator light and voice prompt switches appear, and whether each does what it says.

## Fairbuds 2

1. Take both earbuds out of the case and connect in PairFree, then copy the device report.
2. In media playback, set the starting volume near the middle of its range. Hold the left and right buds
   separately and note which direction each moves the phone's media-volume slider. Check double and triple taps
   on both sides. With a test call, check answer, decline and end separately.
3. In Sound, save or note the existing setting. Create a temporary curve, lower 200 Hz by 6 dB, then allow time
   for the app's readback. Record whether the UI and listening result agree on both buds. Disconnect and reconnect
   to check whether the curve persisted. Restore the previous setting.
4. Record whether the connection report indicates BLE or RFCOMM. A BLE run exercises the characteristic
   writes that carry the split coefficient packets.
