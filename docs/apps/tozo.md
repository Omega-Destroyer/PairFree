---
layout: page
title: "Open-source TOZO Tech alternative"
description: "PairFree is a free, open-source Android and Windows app that controls TOZO earbuds and headphones without the TOZO Tech app: no account, no internet access."
permalink: /open-source-tozo-app/
---

PairFree is a free, open-source Android and Windows app that controls TOZO earbuds and headphones without the TOZO Tech app: no account, no internet access.

PairFree does not need TOZO Tech to run, but only one app can hold the control connection to the earbuds at a time, so close TOZO Tech first.

## What you can control

Each model shows only the settings it has:

- Battery of each earbud and the noise control (off, noise cancelling, transparency, adaptive, wind, leisure and custom pattern with its level), with the modes of the product's own list.
- The ten-band equalizer with the app's 32 presets, the senior parametric curve and Airoha's equalizer coefficients where the product has them.
- Every touch gesture of both earbuds with the actions the product's version of the app allows.
- Game mode, wear detection, two devices at once, LDAC, voice wake-up, spatial sound with head tracking and its calibration, volume balance, the start-up mode and the nod and shake call switch.

## On Windows and Linux too

Almost none of these brands makes a Windows app, so on a PC their earbuds are plain Bluetooth audio. PairFree for Windows is one small portable program (no installer) with the same settings as the Android app, in a window made for a mouse and with a tray icon for the battery and quick switches. It needs Windows 10 (version 1809) or 11, 64-bit, with the earbuds paired in Windows' Bluetooth settings. TOZO is covered.

PairFree for Linux is the same program, drawn with GTK 4 and a system-tray icon. It needs GTK 4 and BlueZ, with the earbuds paired in the system's Bluetooth settings. The few models it cannot open yet are listed in [docs/LINUX.md](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/LINUX.md).

<p><img src="https://omega-destroyer.github.io/PairFree/screenshots/android-home.png" width="250" alt="PairFree on Android: Home"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/android-sound.png" width="250" alt="PairFree on Android: Sound"> <img src="https://omega-destroyer.github.io/PairFree/screenshots/windows-home.png" width="420" alt="PairFree on Windows: Home"></p>

## TOZO models

PairFree knows 189 TOZO models. No model of this brand has been tried on real earbuds with PairFree yet; support comes from the brand's own app and reports.

TOZO support is read from the TOZO Tech app (5.5.2), for the 189 earbuds on its unified Bluetooth LE protocol. The speakers, the smart charging case's screen, the products on the app's Airoha serial and JuXin stacks, the ear fit test and the voice assistants (they need TOZO's servers) are not built; firmware update, factory reset and power off are never sent. It has not been tried with PairFree on any product yet.

If your model is not marked as tried, a device report from you adds it: see [how to help](https://github.com/Omega-Destroyer/PairFree#help-add-your-model).

## What works on each TOZO model

<div style="overflow-x:auto">
<table>
<tr><th>Product (the app's table)</th><th>Mark</th><th>Chip</th><th>Control link</th><th>Status</th></tr>
<tr><td>TOZO OpenRhyme HR V10</td><td>000E</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC2 01</td><td>01</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO JS A1 010E</td><td>010E</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC2 02</td><td>02</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO HSC A1 020E</td><td>020E</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC2Pro 03</td><td>03</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO H20</td><td>030E</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO HSC A1 040E</td><td>040E</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T9 B 05</td><td>05</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO XLX A1 050E</td><td>050E</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T9 S 06</td><td>06</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO XLX T6 060E</td><td>060E</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC2 C 07</td><td>07</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO XLX T6S 070E</td><td>070E</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO XLX T10 080E</td><td>080E</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO XLX T10S 090E</td><td>090E</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO CrystalBuds 0A0E</td><td>0A0E</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO XLX A1 0B0E</td><td>0B0E</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO AeroSound6</td><td>0C0E</td><td>WuQi</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO AeroSound6 Pro</td><td>0D0E</td><td>WuQi</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO JLX AeroSound4</td><td>0E0E</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC9 0F0E</td><td>0F0E</td><td>Bluetrum</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO WQ ZXL AeroSound4 100E</td><td>100E</td><td>BES</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC7 11</td><td>11</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC9 12</td><td>12</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO HT3V2</td><td>120E</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC9Plus</td><td>13</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC20 130E</td><td>130E</td><td>WuQi</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC7Pro</td><td>14</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC20Pro 140E</td><td>140E</td><td>WuQi</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC9Pro</td><td>15</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO AeroSound6Pro 150E</td><td>150E</td><td>WuQi</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC9ProMax</td><td>16</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC9Pro 160E</td><td>160E</td><td>Bluetrum</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO PS E2Pro 170E</td><td>170E</td><td>Bluetrum</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO OpenX2Pro Domestic</td><td>180E</td><td>WuQi</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO QWR A1 190E</td><td>190E</td><td>Bluetrum</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC9 1A0E</td><td>1A0E</td><td>BES</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO A1 1B0E</td><td>1B0E</td><td>Bluetrum</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T6 1C0E</td><td>1C0E</td><td>Bluetrum</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T10 1D0E</td><td>1D0E</td><td>Bluetrum</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO 1E0E</td><td>1E0E</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO 1F0E</td><td>1F0E</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC20 200E</td><td>200E</td><td>WuQi</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC9 21</td><td>21</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC20Pro 210E</td><td>210E</td><td>WuQi</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO DP NC9</td><td>22</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO 220E</td><td>220E</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO DP NC9Pro</td><td>23</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO 230E</td><td>230E</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO 240E</td><td>240E</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO 250E</td><td>250E</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO 260E</td><td>260E</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO 270E</td><td>270E</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO 280E</td><td>280E</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO 290E</td><td>290E</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO 2A0E</td><td>2A0E</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO 2B0E</td><td>2B0E</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO 2D0E</td><td>2D0E</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO 2E0E</td><td>2E0E</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO 300E</td><td>300E</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T6</td><td>31</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO 310E</td><td>310E</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO 320E</td><td>320E</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO 360E</td><td>360E</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T18</td><td>37</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T18S</td><td>38</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T6S</td><td>39</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T10S</td><td>40</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T10</td><td>41</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T6</td><td>44</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO TJ X1</td><td>45</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO LD T20 46</td><td>46</td><td>TianJie</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO TJ T12</td><td>47</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T10</td><td>49</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T12</td><td>50</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO G1 51</td><td>51</td><td>YX</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO G1 52</td><td>52</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T12 53</td><td>53</td><td>YX</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO G1S 55</td><td>55</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T6S Temp</td><td>58</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO A1 61</td><td>61</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T9S 62</td><td>62</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T6U</td><td>63</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T6U</td><td>64</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T10</td><td>65</td><td>YX</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO AgileDots 66</td><td>66</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T10U</td><td>67</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T18B</td><td>69</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC9</td><td>6B</td><td>WuQi</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T10UAI</td><td>6D</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO HT1</td><td>70</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO TJ TonalPods</td><td>71</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T9</td><td>72</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC2 Pro 73</td><td>73</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T12U</td><td>74</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T6</td><td>75</td><td>BES</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T12miniUAI</td><td>76</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T6UAI</td><td>77</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T6</td><td>7B</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T10</td><td>7C</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T12UAI</td><td>7D</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO AnybudsPro</td><td>82</td><td>Bluetrum</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO AnybudsFits</td><td>83</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO AU2312 T6</td><td>84</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO AU2319 T10</td><td>85</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO AU2318 T6</td><td>86</td><td>BES</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO AU2287 T10</td><td>87</td><td>BES</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO OpenReal</td><td>88</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T6U89</td><td>89</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T10U8A</td><td>8A</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO RY Openbuds</td><td>8B</td><td>Realtek</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO HG NC7</td><td>8C</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO HG NC9</td><td>8D</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO HG NC9Plus</td><td>8E</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO HG NC7Pro</td><td>8F</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO HG NC9Pro</td><td>90</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC991</td><td>91</td><td>WuQi</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO OpenRealOTA</td><td>92</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC9Pro</td><td>93</td><td>WuQi</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T20</td><td>94</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO RY O2 95</td><td>95</td><td>Realtek</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T6S97</td><td>97</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T10S98</td><td>98</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO HT2</td><td>99</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO TonalFits</td><td>9A</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO OpenEgo</td><td>9B</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO JX JH X2</td><td>9C</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO A3 9D</td><td>9D</td><td>Bluetrum</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO TonalPods</td><td>9E</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO E20</td><td>9F</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO H10</td><td>A0</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO E21</td><td>A1</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO JH Z6</td><td>A2</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO A4</td><td>A4</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T6A5</td><td>A5</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T10A6</td><td>A6</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO HG NC7 A8</td><td>A8</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO HG NC7Pro A9</td><td>A9</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T12SAA</td><td>AA</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T21</td><td>AB</td><td>Airoha</td><td>BLE (or the Airoha SDK&#x27;s serial service)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO JX NC3</td><td>AC</td><td>BES</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO E1AD</td><td>AD</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO AgileSoloAE</td><td>AE</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO E2AF</td><td>AF</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO AgileNovaB0</td><td>B0</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO WLT NC9</td><td>B1</td><td>BES</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO HA1B2</td><td>B2</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO OpenEarRing</td><td>B3</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO ColorPods</td><td>B40D</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO B50D</td><td>B50D</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO AgileDots2 B70D</td><td>B70D</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO OpenWear</td><td>B80D</td><td>Realtek</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T6</td><td>B90D</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T10</td><td>BA0D</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T20</td><td>BB0D</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO H100BD</td><td>BD0D</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO HSC A1 BE0D</td><td>BE0D</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO WLT AeroSound</td><td>BF0D</td><td>BES</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO JX AeroSound2</td><td>C20D</td><td>BES</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T6S</td><td>C30D</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T10S</td><td>C40D</td><td>JuXin</td><td>BLE (JuXin service, not built)</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO SY OpenEgo</td><td>C50D</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO OpenRhymeTest</td><td>C7</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO OpenRhyme</td><td>C70D</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO EvoScreen</td><td>C80D</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO XRX CrystalPods</td><td>C90D</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO XRX AeroSound3</td><td>CA0D</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO JX NC3 HR</td><td>CB0D</td><td>BES</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO JX AeroSound2 HR</td><td>CC0D</td><td>BES</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO WLT NC9 HR</td><td>CD0D</td><td>BES</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO WLT AeroSound HR</td><td>CE0D</td><td>BES</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO OpenEarRing HR</td><td>CF0D</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO OpenRhyme HR</td><td>D00D</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO XRX CrystalPods 2</td><td>D10D</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO GoldenX2Pro</td><td>D30D</td><td>Bluetrum</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC20</td><td>D40D</td><td>WuQi</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO NC20Pro</td><td>D50D</td><td>WuQi</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO OpenX2Pro</td><td>D60D</td><td>WuQi</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T6 D70D</td><td>D70D</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T10 D80D</td><td>D80D</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO A1</td><td>D90D</td><td>Bluetrum</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T6S DB0D</td><td>DB0D</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO T10S DC0D</td><td>DC0D</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO HT3</td><td>DD0D</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO QuietFit</td><td>DE0D</td><td>BES</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO OpenEarRing HR V10</td><td>DF0D</td><td>Jieli</td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO E0</td><td>E0</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
<tr><td>TOZO E1</td><td>E1</td><td></td><td>BLE</td><td>Awaiting hardware test</td></tr>
</table>
</div>

The same list is on [GitHub](https://github.com/Omega-Destroyer/PairFree/blob/main/docs/devices/tozo.md).

## Why use PairFree

- **No account and no internet.** The app has no internet permission, so it cannot go online.
- **One app for several brands.** The same screens for every brand, instead of one app per pair of earbuds.
- **Open source.** GPL-3.0; the protocol is documented in the repository with tests, so anyone can check what the app sends to the earbuds.
- **Small and quick:** about 8 MB on Android and 26 MB on Windows and Linux, and reproducible: the published APK can be rebuilt from the source.
- **On Windows and Linux as well as Android,** where most of these brands have no app at all.

## Get PairFree

On Android, PairFree is on [F-Droid](https://f-droid.org/packages/io.github.omegadestroyer.pairfree/) and on the [GitHub releases page](https://github.com/Omega-Destroyer/PairFree/releases/latest); it needs Android 12 or later. On Windows 10 or 11, download `PairFree.exe` from the same releases page and run it. On Linux, download `PairFree-<version>-linux-x86_64.tar.gz` from the releases page, unpack it and run `./install.sh` or `./PairFree`.

## Other brands

PairFree controls earbuds of other brands too:

- [SOUNDPEATS](https://omega-destroyer.github.io/PairFree/open-source-soundpeats-app/)
- [Soundcore](https://omega-destroyer.github.io/PairFree/open-source-soundcore-app/)
- [Bose](https://omega-destroyer.github.io/PairFree/open-source-bose-app/)
- [JBL](https://omega-destroyer.github.io/PairFree/open-source-jbl-app/)
- [Sony](https://omega-destroyer.github.io/PairFree/open-source-sony-app/)
- [Samsung Galaxy Buds](https://omega-destroyer.github.io/PairFree/open-source-galaxy-buds-app/)
- [AirPods and Beats](https://omega-destroyer.github.io/PairFree/open-source-airpods-beats-app/)
- [Nothing and CMF](https://omega-destroyer.github.io/PairFree/open-source-nothing-app/)
- [Google Pixel Buds](https://omega-destroyer.github.io/PairFree/open-source-pixel-buds-app/)
- [QCY](https://omega-destroyer.github.io/PairFree/open-source-qcy-app/)
- [1MORE](https://omega-destroyer.github.io/PairFree/open-source-1more-app/)
- [EarFun](https://omega-destroyer.github.io/PairFree/open-source-earfun-app/)
- [Cambridge Audio](https://omega-destroyer.github.io/PairFree/open-source-cambridge-app/)
- [Sennheiser](https://omega-destroyer.github.io/PairFree/open-source-sennheiser-app/)
- [Jabra](https://omega-destroyer.github.io/PairFree/open-source-jabra-app/)
- [Skullcandy](https://omega-destroyer.github.io/PairFree/open-source-skullcandy-app/)
- [Baseus](https://omega-destroyer.github.io/PairFree/open-source-baseus-app/)
- [Dell Audio](https://omega-destroyer.github.io/PairFree/open-source-dell-app/)
- [Fairphone](https://omega-destroyer.github.io/PairFree/open-source-fairbuds-app/)
- [Moondrop](https://omega-destroyer.github.io/PairFree/open-source-moondrop-app/)
- [Huawei and Honor](https://omega-destroyer.github.io/PairFree/open-source-huawei-app/)
- [OnePlus, OPPO and realme](https://omega-destroyer.github.io/PairFree/open-source-oneplus-app/)
- [Yandex](https://omega-destroyer.github.io/PairFree/open-source-yandex-app/)
- [Beyerdynamic](https://omega-destroyer.github.io/PairFree/open-source-beyerdynamic-app/)
- [Teufel](https://omega-destroyer.github.io/PairFree/open-source-teufel-app/)
- [Motorola](https://omega-destroyer.github.io/PairFree/open-source-motorola-app/)
- [KZ](https://omega-destroyer.github.io/PairFree/open-source-kz-app/)
- [Xiaomi](https://omega-destroyer.github.io/PairFree/open-source-xiaomi-app/)

---

PairFree is an independent project. It is not affiliated with or endorsed by SOUNDPEATS, Anker, Samsung, Sony, Bose, Harman (JBL), Apple, Nothing, Google, QCY, 1MORE, EarFun, Cambridge Audio, Sennheiser, Jabra, Skullcandy, Huawei, Honor, OnePlus or OPPO; the names are used to say which earbuds it works with.
