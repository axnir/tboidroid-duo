/* made by build.sh from winmm.txt: Windows' own winmm.dll, looked for the first time each one is used */
.text
.globl _x_CloseDriver
_x_CloseDriver: jmp *(_real+0)
lazy_0: pushl $0
 jmp lazy
.globl _x_DefDriverProc
_x_DefDriverProc: jmp *(_real+4)
lazy_1: pushl $1
 jmp lazy
.globl _x_DriverCallback
_x_DriverCallback: jmp *(_real+8)
lazy_2: pushl $2
 jmp lazy
.globl _x_DrvClose
_x_DrvClose: jmp *(_real+12)
lazy_3: pushl $3
 jmp lazy
.globl _x_DrvDefDriverProc
_x_DrvDefDriverProc: jmp *(_real+16)
lazy_4: pushl $4
 jmp lazy
.globl _x_DrvGetModuleHandle
_x_DrvGetModuleHandle: jmp *(_real+20)
lazy_5: pushl $5
 jmp lazy
.globl _x_DrvOpen
_x_DrvOpen: jmp *(_real+24)
lazy_6: pushl $6
 jmp lazy
.globl _x_DrvOpenA
_x_DrvOpenA: jmp *(_real+28)
lazy_7: pushl $7
 jmp lazy
.globl _x_DrvSendMessage
_x_DrvSendMessage: jmp *(_real+32)
lazy_8: pushl $8
 jmp lazy
.globl _x_GetDriverFlags
_x_GetDriverFlags: jmp *(_real+36)
lazy_9: pushl $9
 jmp lazy
.globl _x_GetDriverModuleHandle
_x_GetDriverModuleHandle: jmp *(_real+40)
lazy_10: pushl $10
 jmp lazy
.globl _x_OpenDriver
_x_OpenDriver: jmp *(_real+44)
lazy_11: pushl $11
 jmp lazy
.globl _x_OpenDriverA
_x_OpenDriverA: jmp *(_real+48)
lazy_12: pushl $12
 jmp lazy
.globl _x_PlaySound
_x_PlaySound: jmp *(_real+52)
lazy_13: pushl $13
 jmp lazy
.globl _x_PlaySoundA
_x_PlaySoundA: jmp *(_real+56)
lazy_14: pushl $14
 jmp lazy
.globl _x_PlaySoundW
_x_PlaySoundW: jmp *(_real+60)
lazy_15: pushl $15
 jmp lazy
.globl _x_SendDriverMessage
_x_SendDriverMessage: jmp *(_real+64)
lazy_16: pushl $16
 jmp lazy
.globl _x_auxGetDevCapsA
_x_auxGetDevCapsA: jmp *(_real+68)
lazy_17: pushl $17
 jmp lazy
.globl _x_auxGetDevCapsW
_x_auxGetDevCapsW: jmp *(_real+72)
lazy_18: pushl $18
 jmp lazy
.globl _x_auxGetNumDevs
_x_auxGetNumDevs: jmp *(_real+76)
lazy_19: pushl $19
 jmp lazy
.globl _x_auxGetVolume
_x_auxGetVolume: jmp *(_real+80)
lazy_20: pushl $20
 jmp lazy
.globl _x_auxOutMessage
_x_auxOutMessage: jmp *(_real+84)
lazy_21: pushl $21
 jmp lazy
.globl _x_auxSetVolume
_x_auxSetVolume: jmp *(_real+88)
lazy_22: pushl $22
 jmp lazy
.globl _x_joyConfigChanged
_x_joyConfigChanged: jmp *(_real+92)
lazy_23: pushl $23
 jmp lazy
.globl _x_joyGetDevCapsA
_x_joyGetDevCapsA: jmp *(_real+96)
lazy_24: pushl $24
 jmp lazy
.globl _x_joyGetDevCapsW
_x_joyGetDevCapsW: jmp *(_real+100)
lazy_25: pushl $25
 jmp lazy
.globl _x_joyGetNumDevs
_x_joyGetNumDevs: jmp *(_real+104)
lazy_26: pushl $26
 jmp lazy
.globl _x_joyGetPos
_x_joyGetPos: jmp *(_real+108)
lazy_27: pushl $27
 jmp lazy
.globl _x_joyGetPosEx
_x_joyGetPosEx: jmp *(_real+112)
lazy_28: pushl $28
 jmp lazy
.globl _x_joyGetThreshold
_x_joyGetThreshold: jmp *(_real+116)
lazy_29: pushl $29
 jmp lazy
.globl _x_joyReleaseCapture
_x_joyReleaseCapture: jmp *(_real+120)
lazy_30: pushl $30
 jmp lazy
.globl _x_joySetCapture
_x_joySetCapture: jmp *(_real+124)
lazy_31: pushl $31
 jmp lazy
.globl _x_joySetThreshold
_x_joySetThreshold: jmp *(_real+128)
lazy_32: pushl $32
 jmp lazy
.globl _x_mciDriverNotify
_x_mciDriverNotify: jmp *(_real+132)
lazy_33: pushl $33
 jmp lazy
.globl _x_mciDriverYield
_x_mciDriverYield: jmp *(_real+136)
lazy_34: pushl $34
 jmp lazy
.globl _x_mciExecute
_x_mciExecute: jmp *(_real+140)
lazy_35: pushl $35
 jmp lazy
.globl _x_mciFreeCommandResource
_x_mciFreeCommandResource: jmp *(_real+144)
lazy_36: pushl $36
 jmp lazy
.globl _x_mciGetCreatorTask
_x_mciGetCreatorTask: jmp *(_real+148)
lazy_37: pushl $37
 jmp lazy
.globl _x_mciGetDeviceIDA
_x_mciGetDeviceIDA: jmp *(_real+152)
lazy_38: pushl $38
 jmp lazy
.globl _x_mciGetDeviceIDFromElementIDA
_x_mciGetDeviceIDFromElementIDA: jmp *(_real+156)
lazy_39: pushl $39
 jmp lazy
.globl _x_mciGetDeviceIDFromElementIDW
_x_mciGetDeviceIDFromElementIDW: jmp *(_real+160)
lazy_40: pushl $40
 jmp lazy
.globl _x_mciGetDeviceIDW
_x_mciGetDeviceIDW: jmp *(_real+164)
lazy_41: pushl $41
 jmp lazy
.globl _x_mciGetDriverData
_x_mciGetDriverData: jmp *(_real+168)
lazy_42: pushl $42
 jmp lazy
.globl _x_mciGetErrorStringA
_x_mciGetErrorStringA: jmp *(_real+172)
lazy_43: pushl $43
 jmp lazy
.globl _x_mciGetErrorStringW
_x_mciGetErrorStringW: jmp *(_real+176)
lazy_44: pushl $44
 jmp lazy
.globl _x_mciGetYieldProc
_x_mciGetYieldProc: jmp *(_real+180)
lazy_45: pushl $45
 jmp lazy
.globl _x_mciLoadCommandResource
_x_mciLoadCommandResource: jmp *(_real+184)
lazy_46: pushl $46
 jmp lazy
.globl _x_mciSendCommandA
_x_mciSendCommandA: jmp *(_real+188)
lazy_47: pushl $47
 jmp lazy
.globl _x_mciSendCommandW
_x_mciSendCommandW: jmp *(_real+192)
lazy_48: pushl $48
 jmp lazy
.globl _x_mciSendStringA
_x_mciSendStringA: jmp *(_real+196)
lazy_49: pushl $49
 jmp lazy
.globl _x_mciSendStringW
_x_mciSendStringW: jmp *(_real+200)
lazy_50: pushl $50
 jmp lazy
.globl _x_mciSetDriverData
_x_mciSetDriverData: jmp *(_real+204)
lazy_51: pushl $51
 jmp lazy
.globl _x_mciSetYieldProc
_x_mciSetYieldProc: jmp *(_real+208)
lazy_52: pushl $52
 jmp lazy
.globl _x_midiConnect
_x_midiConnect: jmp *(_real+212)
lazy_53: pushl $53
 jmp lazy
.globl _x_midiDisconnect
_x_midiDisconnect: jmp *(_real+216)
lazy_54: pushl $54
 jmp lazy
.globl _x_midiInAddBuffer
_x_midiInAddBuffer: jmp *(_real+220)
lazy_55: pushl $55
 jmp lazy
.globl _x_midiInClose
_x_midiInClose: jmp *(_real+224)
lazy_56: pushl $56
 jmp lazy
.globl _x_midiInGetDevCapsA
_x_midiInGetDevCapsA: jmp *(_real+228)
lazy_57: pushl $57
 jmp lazy
.globl _x_midiInGetDevCapsW
_x_midiInGetDevCapsW: jmp *(_real+232)
lazy_58: pushl $58
 jmp lazy
.globl _x_midiInGetErrorTextA
_x_midiInGetErrorTextA: jmp *(_real+236)
lazy_59: pushl $59
 jmp lazy
.globl _x_midiInGetErrorTextW
_x_midiInGetErrorTextW: jmp *(_real+240)
lazy_60: pushl $60
 jmp lazy
.globl _x_midiInGetID
_x_midiInGetID: jmp *(_real+244)
lazy_61: pushl $61
 jmp lazy
.globl _x_midiInGetNumDevs
_x_midiInGetNumDevs: jmp *(_real+248)
lazy_62: pushl $62
 jmp lazy
.globl _x_midiInMessage
_x_midiInMessage: jmp *(_real+252)
lazy_63: pushl $63
 jmp lazy
.globl _x_midiInOpen
_x_midiInOpen: jmp *(_real+256)
lazy_64: pushl $64
 jmp lazy
.globl _x_midiInPrepareHeader
_x_midiInPrepareHeader: jmp *(_real+260)
lazy_65: pushl $65
 jmp lazy
.globl _x_midiInReset
_x_midiInReset: jmp *(_real+264)
lazy_66: pushl $66
 jmp lazy
.globl _x_midiInStart
_x_midiInStart: jmp *(_real+268)
lazy_67: pushl $67
 jmp lazy
.globl _x_midiInStop
_x_midiInStop: jmp *(_real+272)
lazy_68: pushl $68
 jmp lazy
.globl _x_midiInUnprepareHeader
_x_midiInUnprepareHeader: jmp *(_real+276)
lazy_69: pushl $69
 jmp lazy
.globl _x_midiOutCacheDrumPatches
_x_midiOutCacheDrumPatches: jmp *(_real+280)
lazy_70: pushl $70
 jmp lazy
.globl _x_midiOutCachePatches
_x_midiOutCachePatches: jmp *(_real+284)
lazy_71: pushl $71
 jmp lazy
.globl _x_midiOutClose
_x_midiOutClose: jmp *(_real+288)
lazy_72: pushl $72
 jmp lazy
.globl _x_midiOutGetDevCapsA
_x_midiOutGetDevCapsA: jmp *(_real+292)
lazy_73: pushl $73
 jmp lazy
.globl _x_midiOutGetDevCapsW
_x_midiOutGetDevCapsW: jmp *(_real+296)
lazy_74: pushl $74
 jmp lazy
.globl _x_midiOutGetErrorTextA
_x_midiOutGetErrorTextA: jmp *(_real+300)
lazy_75: pushl $75
 jmp lazy
.globl _x_midiOutGetErrorTextW
_x_midiOutGetErrorTextW: jmp *(_real+304)
lazy_76: pushl $76
 jmp lazy
.globl _x_midiOutGetID
_x_midiOutGetID: jmp *(_real+308)
lazy_77: pushl $77
 jmp lazy
.globl _x_midiOutGetNumDevs
_x_midiOutGetNumDevs: jmp *(_real+312)
lazy_78: pushl $78
 jmp lazy
.globl _x_midiOutGetVolume
_x_midiOutGetVolume: jmp *(_real+316)
lazy_79: pushl $79
 jmp lazy
.globl _x_midiOutLongMsg
_x_midiOutLongMsg: jmp *(_real+320)
lazy_80: pushl $80
 jmp lazy
.globl _x_midiOutMessage
_x_midiOutMessage: jmp *(_real+324)
lazy_81: pushl $81
 jmp lazy
.globl _x_midiOutOpen
_x_midiOutOpen: jmp *(_real+328)
lazy_82: pushl $82
 jmp lazy
.globl _x_midiOutPrepareHeader
_x_midiOutPrepareHeader: jmp *(_real+332)
lazy_83: pushl $83
 jmp lazy
.globl _x_midiOutReset
_x_midiOutReset: jmp *(_real+336)
lazy_84: pushl $84
 jmp lazy
.globl _x_midiOutSetVolume
_x_midiOutSetVolume: jmp *(_real+340)
lazy_85: pushl $85
 jmp lazy
.globl _x_midiOutShortMsg
_x_midiOutShortMsg: jmp *(_real+344)
lazy_86: pushl $86
 jmp lazy
.globl _x_midiOutUnprepareHeader
_x_midiOutUnprepareHeader: jmp *(_real+348)
lazy_87: pushl $87
 jmp lazy
.globl _x_midiStreamClose
_x_midiStreamClose: jmp *(_real+352)
lazy_88: pushl $88
 jmp lazy
.globl _x_midiStreamOpen
_x_midiStreamOpen: jmp *(_real+356)
lazy_89: pushl $89
 jmp lazy
.globl _x_midiStreamOut
_x_midiStreamOut: jmp *(_real+360)
lazy_90: pushl $90
 jmp lazy
.globl _x_midiStreamPause
_x_midiStreamPause: jmp *(_real+364)
lazy_91: pushl $91
 jmp lazy
.globl _x_midiStreamPosition
_x_midiStreamPosition: jmp *(_real+368)
lazy_92: pushl $92
 jmp lazy
.globl _x_midiStreamProperty
_x_midiStreamProperty: jmp *(_real+372)
lazy_93: pushl $93
 jmp lazy
.globl _x_midiStreamRestart
_x_midiStreamRestart: jmp *(_real+376)
lazy_94: pushl $94
 jmp lazy
.globl _x_midiStreamStop
_x_midiStreamStop: jmp *(_real+380)
lazy_95: pushl $95
 jmp lazy
.globl _x_mixerClose
_x_mixerClose: jmp *(_real+384)
lazy_96: pushl $96
 jmp lazy
.globl _x_mixerGetControlDetailsA
_x_mixerGetControlDetailsA: jmp *(_real+388)
lazy_97: pushl $97
 jmp lazy
.globl _x_mixerGetControlDetailsW
_x_mixerGetControlDetailsW: jmp *(_real+392)
lazy_98: pushl $98
 jmp lazy
.globl _x_mixerGetDevCapsA
_x_mixerGetDevCapsA: jmp *(_real+396)
lazy_99: pushl $99
 jmp lazy
.globl _x_mixerGetDevCapsW
_x_mixerGetDevCapsW: jmp *(_real+400)
lazy_100: pushl $100
 jmp lazy
.globl _x_mixerGetID
_x_mixerGetID: jmp *(_real+404)
lazy_101: pushl $101
 jmp lazy
.globl _x_mixerGetLineControlsA
_x_mixerGetLineControlsA: jmp *(_real+408)
lazy_102: pushl $102
 jmp lazy
.globl _x_mixerGetLineControlsW
_x_mixerGetLineControlsW: jmp *(_real+412)
lazy_103: pushl $103
 jmp lazy
.globl _x_mixerGetLineInfoA
_x_mixerGetLineInfoA: jmp *(_real+416)
lazy_104: pushl $104
 jmp lazy
.globl _x_mixerGetLineInfoW
_x_mixerGetLineInfoW: jmp *(_real+420)
lazy_105: pushl $105
 jmp lazy
.globl _x_mixerGetNumDevs
_x_mixerGetNumDevs: jmp *(_real+424)
lazy_106: pushl $106
 jmp lazy
.globl _x_mixerMessage
_x_mixerMessage: jmp *(_real+428)
lazy_107: pushl $107
 jmp lazy
.globl _x_mixerOpen
_x_mixerOpen: jmp *(_real+432)
lazy_108: pushl $108
 jmp lazy
.globl _x_mixerSetControlDetails
_x_mixerSetControlDetails: jmp *(_real+436)
lazy_109: pushl $109
 jmp lazy
.globl _x_mmGetCurrentTask
_x_mmGetCurrentTask: jmp *(_real+440)
lazy_110: pushl $110
 jmp lazy
.globl _x_mmTaskBlock
_x_mmTaskBlock: jmp *(_real+444)
lazy_111: pushl $111
 jmp lazy
.globl _x_mmTaskCreate
_x_mmTaskCreate: jmp *(_real+448)
lazy_112: pushl $112
 jmp lazy
.globl _x_mmTaskSignal
_x_mmTaskSignal: jmp *(_real+452)
lazy_113: pushl $113
 jmp lazy
.globl _x_mmTaskYield
_x_mmTaskYield: jmp *(_real+456)
lazy_114: pushl $114
 jmp lazy
.globl _x_mmioAdvance
_x_mmioAdvance: jmp *(_real+460)
lazy_115: pushl $115
 jmp lazy
.globl _x_mmioAscend
_x_mmioAscend: jmp *(_real+464)
lazy_116: pushl $116
 jmp lazy
.globl _x_mmioClose
_x_mmioClose: jmp *(_real+468)
lazy_117: pushl $117
 jmp lazy
.globl _x_mmioCreateChunk
_x_mmioCreateChunk: jmp *(_real+472)
lazy_118: pushl $118
 jmp lazy
.globl _x_mmioDescend
_x_mmioDescend: jmp *(_real+476)
lazy_119: pushl $119
 jmp lazy
.globl _x_mmioFlush
_x_mmioFlush: jmp *(_real+480)
lazy_120: pushl $120
 jmp lazy
.globl _x_mmioGetInfo
_x_mmioGetInfo: jmp *(_real+484)
lazy_121: pushl $121
 jmp lazy
.globl _x_mmioInstallIOProc16
_x_mmioInstallIOProc16: jmp *(_real+488)
lazy_122: pushl $122
 jmp lazy
.globl _x_mmioInstallIOProcA
_x_mmioInstallIOProcA: jmp *(_real+492)
lazy_123: pushl $123
 jmp lazy
.globl _x_mmioInstallIOProcW
_x_mmioInstallIOProcW: jmp *(_real+496)
lazy_124: pushl $124
 jmp lazy
.globl _x_mmioOpenA
_x_mmioOpenA: jmp *(_real+500)
lazy_125: pushl $125
 jmp lazy
.globl _x_mmioOpenW
_x_mmioOpenW: jmp *(_real+504)
lazy_126: pushl $126
 jmp lazy
.globl _x_mmioRead
_x_mmioRead: jmp *(_real+508)
lazy_127: pushl $127
 jmp lazy
.globl _x_mmioRenameA
_x_mmioRenameA: jmp *(_real+512)
lazy_128: pushl $128
 jmp lazy
.globl _x_mmioRenameW
_x_mmioRenameW: jmp *(_real+516)
lazy_129: pushl $129
 jmp lazy
.globl _x_mmioSeek
_x_mmioSeek: jmp *(_real+520)
lazy_130: pushl $130
 jmp lazy
.globl _x_mmioSendMessage
_x_mmioSendMessage: jmp *(_real+524)
lazy_131: pushl $131
 jmp lazy
.globl _x_mmioSetBuffer
_x_mmioSetBuffer: jmp *(_real+528)
lazy_132: pushl $132
 jmp lazy
.globl _x_mmioSetInfo
_x_mmioSetInfo: jmp *(_real+532)
lazy_133: pushl $133
 jmp lazy
.globl _x_mmioStringToFOURCCA
_x_mmioStringToFOURCCA: jmp *(_real+536)
lazy_134: pushl $134
 jmp lazy
.globl _x_mmioStringToFOURCCW
_x_mmioStringToFOURCCW: jmp *(_real+540)
lazy_135: pushl $135
 jmp lazy
.globl _x_mmioWrite
_x_mmioWrite: jmp *(_real+544)
lazy_136: pushl $136
 jmp lazy
.globl _x_mmsystemGetVersion
_x_mmsystemGetVersion: jmp *(_real+548)
lazy_137: pushl $137
 jmp lazy
.globl _x_sndPlaySoundA
_x_sndPlaySoundA: jmp *(_real+552)
lazy_138: pushl $138
 jmp lazy
.globl _x_sndPlaySoundW
_x_sndPlaySoundW: jmp *(_real+556)
lazy_139: pushl $139
 jmp lazy
.globl _x_timeBeginPeriod
_x_timeBeginPeriod: jmp *(_real+560)
lazy_140: pushl $140
 jmp lazy
.globl _x_timeEndPeriod
_x_timeEndPeriod: jmp *(_real+564)
lazy_141: pushl $141
 jmp lazy
.globl _x_timeGetDevCaps
_x_timeGetDevCaps: jmp *(_real+568)
lazy_142: pushl $142
 jmp lazy
.globl _x_timeGetSystemTime
_x_timeGetSystemTime: jmp *(_real+572)
lazy_143: pushl $143
 jmp lazy
.globl _x_timeGetTime
_x_timeGetTime: jmp *(_real+576)
lazy_144: pushl $144
 jmp lazy
.globl _x_timeKillEvent
_x_timeKillEvent: jmp *(_real+580)
lazy_145: pushl $145
 jmp lazy
.globl _x_timeSetEvent
_x_timeSetEvent: jmp *(_real+584)
lazy_146: pushl $146
 jmp lazy
.globl _x_waveInAddBuffer
_x_waveInAddBuffer: jmp *(_real+588)
lazy_147: pushl $147
 jmp lazy
.globl _x_waveInClose
_x_waveInClose: jmp *(_real+592)
lazy_148: pushl $148
 jmp lazy
.globl _x_waveInGetDevCapsA
_x_waveInGetDevCapsA: jmp *(_real+596)
lazy_149: pushl $149
 jmp lazy
.globl _x_waveInGetDevCapsW
_x_waveInGetDevCapsW: jmp *(_real+600)
lazy_150: pushl $150
 jmp lazy
.globl _x_waveInGetErrorTextA
_x_waveInGetErrorTextA: jmp *(_real+604)
lazy_151: pushl $151
 jmp lazy
.globl _x_waveInGetErrorTextW
_x_waveInGetErrorTextW: jmp *(_real+608)
lazy_152: pushl $152
 jmp lazy
.globl _x_waveInGetID
_x_waveInGetID: jmp *(_real+612)
lazy_153: pushl $153
 jmp lazy
.globl _x_waveInGetNumDevs
_x_waveInGetNumDevs: jmp *(_real+616)
lazy_154: pushl $154
 jmp lazy
.globl _x_waveInGetPosition
_x_waveInGetPosition: jmp *(_real+620)
lazy_155: pushl $155
 jmp lazy
.globl _x_waveInMessage
_x_waveInMessage: jmp *(_real+624)
lazy_156: pushl $156
 jmp lazy
.globl _x_waveInOpen
_x_waveInOpen: jmp *(_real+628)
lazy_157: pushl $157
 jmp lazy
.globl _x_waveInPrepareHeader
_x_waveInPrepareHeader: jmp *(_real+632)
lazy_158: pushl $158
 jmp lazy
.globl _x_waveInReset
_x_waveInReset: jmp *(_real+636)
lazy_159: pushl $159
 jmp lazy
.globl _x_waveInStart
_x_waveInStart: jmp *(_real+640)
lazy_160: pushl $160
 jmp lazy
.globl _x_waveInStop
_x_waveInStop: jmp *(_real+644)
lazy_161: pushl $161
 jmp lazy
.globl _x_waveInUnprepareHeader
_x_waveInUnprepareHeader: jmp *(_real+648)
lazy_162: pushl $162
 jmp lazy
.globl _x_waveOutBreakLoop
_x_waveOutBreakLoop: jmp *(_real+652)
lazy_163: pushl $163
 jmp lazy
.globl _x_waveOutClose
_x_waveOutClose: jmp *(_real+656)
lazy_164: pushl $164
 jmp lazy
.globl _x_waveOutGetDevCapsA
_x_waveOutGetDevCapsA: jmp *(_real+660)
lazy_165: pushl $165
 jmp lazy
.globl _x_waveOutGetDevCapsW
_x_waveOutGetDevCapsW: jmp *(_real+664)
lazy_166: pushl $166
 jmp lazy
.globl _x_waveOutGetErrorTextA
_x_waveOutGetErrorTextA: jmp *(_real+668)
lazy_167: pushl $167
 jmp lazy
.globl _x_waveOutGetErrorTextW
_x_waveOutGetErrorTextW: jmp *(_real+672)
lazy_168: pushl $168
 jmp lazy
.globl _x_waveOutGetID
_x_waveOutGetID: jmp *(_real+676)
lazy_169: pushl $169
 jmp lazy
.globl _x_waveOutGetNumDevs
_x_waveOutGetNumDevs: jmp *(_real+680)
lazy_170: pushl $170
 jmp lazy
.globl _x_waveOutGetPitch
_x_waveOutGetPitch: jmp *(_real+684)
lazy_171: pushl $171
 jmp lazy
.globl _x_waveOutGetPlaybackRate
_x_waveOutGetPlaybackRate: jmp *(_real+688)
lazy_172: pushl $172
 jmp lazy
.globl _x_waveOutGetPosition
_x_waveOutGetPosition: jmp *(_real+692)
lazy_173: pushl $173
 jmp lazy
.globl _x_waveOutGetVolume
_x_waveOutGetVolume: jmp *(_real+696)
lazy_174: pushl $174
 jmp lazy
.globl _x_waveOutMessage
_x_waveOutMessage: jmp *(_real+700)
lazy_175: pushl $175
 jmp lazy
.globl _x_waveOutOpen
_x_waveOutOpen: jmp *(_real+704)
lazy_176: pushl $176
 jmp lazy
.globl _x_waveOutPause
_x_waveOutPause: jmp *(_real+708)
lazy_177: pushl $177
 jmp lazy
.globl _x_waveOutPrepareHeader
_x_waveOutPrepareHeader: jmp *(_real+712)
lazy_178: pushl $178
 jmp lazy
.globl _x_waveOutReset
_x_waveOutReset: jmp *(_real+716)
lazy_179: pushl $179
 jmp lazy
.globl _x_waveOutRestart
_x_waveOutRestart: jmp *(_real+720)
lazy_180: pushl $180
 jmp lazy
.globl _x_waveOutSetPitch
_x_waveOutSetPitch: jmp *(_real+724)
lazy_181: pushl $181
 jmp lazy
.globl _x_waveOutSetPlaybackRate
_x_waveOutSetPlaybackRate: jmp *(_real+728)
lazy_182: pushl $182
 jmp lazy
.globl _x_waveOutSetVolume
_x_waveOutSetVolume: jmp *(_real+732)
lazy_183: pushl $183
 jmp lazy
.globl _x_waveOutUnprepareHeader
_x_waveOutUnprepareHeader: jmp *(_real+736)
lazy_184: pushl $184
 jmp lazy
.globl _x_waveOutWrite
_x_waveOutWrite: jmp *(_real+740)
lazy_185: pushl $185
 jmp lazy
lazy: pushal
 pushl 32(%esp)
 call _link_winmm
 addl $4, %esp
 popal
 addl $4, %esp
 jmp *_link_found
.data
.globl _real
_real:
 .long lazy_0
 .long lazy_1
 .long lazy_2
 .long lazy_3
 .long lazy_4
 .long lazy_5
 .long lazy_6
 .long lazy_7
 .long lazy_8
 .long lazy_9
 .long lazy_10
 .long lazy_11
 .long lazy_12
 .long lazy_13
 .long lazy_14
 .long lazy_15
 .long lazy_16
 .long lazy_17
 .long lazy_18
 .long lazy_19
 .long lazy_20
 .long lazy_21
 .long lazy_22
 .long lazy_23
 .long lazy_24
 .long lazy_25
 .long lazy_26
 .long lazy_27
 .long lazy_28
 .long lazy_29
 .long lazy_30
 .long lazy_31
 .long lazy_32
 .long lazy_33
 .long lazy_34
 .long lazy_35
 .long lazy_36
 .long lazy_37
 .long lazy_38
 .long lazy_39
 .long lazy_40
 .long lazy_41
 .long lazy_42
 .long lazy_43
 .long lazy_44
 .long lazy_45
 .long lazy_46
 .long lazy_47
 .long lazy_48
 .long lazy_49
 .long lazy_50
 .long lazy_51
 .long lazy_52
 .long lazy_53
 .long lazy_54
 .long lazy_55
 .long lazy_56
 .long lazy_57
 .long lazy_58
 .long lazy_59
 .long lazy_60
 .long lazy_61
 .long lazy_62
 .long lazy_63
 .long lazy_64
 .long lazy_65
 .long lazy_66
 .long lazy_67
 .long lazy_68
 .long lazy_69
 .long lazy_70
 .long lazy_71
 .long lazy_72
 .long lazy_73
 .long lazy_74
 .long lazy_75
 .long lazy_76
 .long lazy_77
 .long lazy_78
 .long lazy_79
 .long lazy_80
 .long lazy_81
 .long lazy_82
 .long lazy_83
 .long lazy_84
 .long lazy_85
 .long lazy_86
 .long lazy_87
 .long lazy_88
 .long lazy_89
 .long lazy_90
 .long lazy_91
 .long lazy_92
 .long lazy_93
 .long lazy_94
 .long lazy_95
 .long lazy_96
 .long lazy_97
 .long lazy_98
 .long lazy_99
 .long lazy_100
 .long lazy_101
 .long lazy_102
 .long lazy_103
 .long lazy_104
 .long lazy_105
 .long lazy_106
 .long lazy_107
 .long lazy_108
 .long lazy_109
 .long lazy_110
 .long lazy_111
 .long lazy_112
 .long lazy_113
 .long lazy_114
 .long lazy_115
 .long lazy_116
 .long lazy_117
 .long lazy_118
 .long lazy_119
 .long lazy_120
 .long lazy_121
 .long lazy_122
 .long lazy_123
 .long lazy_124
 .long lazy_125
 .long lazy_126
 .long lazy_127
 .long lazy_128
 .long lazy_129
 .long lazy_130
 .long lazy_131
 .long lazy_132
 .long lazy_133
 .long lazy_134
 .long lazy_135
 .long lazy_136
 .long lazy_137
 .long lazy_138
 .long lazy_139
 .long lazy_140
 .long lazy_141
 .long lazy_142
 .long lazy_143
 .long lazy_144
 .long lazy_145
 .long lazy_146
 .long lazy_147
 .long lazy_148
 .long lazy_149
 .long lazy_150
 .long lazy_151
 .long lazy_152
 .long lazy_153
 .long lazy_154
 .long lazy_155
 .long lazy_156
 .long lazy_157
 .long lazy_158
 .long lazy_159
 .long lazy_160
 .long lazy_161
 .long lazy_162
 .long lazy_163
 .long lazy_164
 .long lazy_165
 .long lazy_166
 .long lazy_167
 .long lazy_168
 .long lazy_169
 .long lazy_170
 .long lazy_171
 .long lazy_172
 .long lazy_173
 .long lazy_174
 .long lazy_175
 .long lazy_176
 .long lazy_177
 .long lazy_178
 .long lazy_179
 .long lazy_180
 .long lazy_181
 .long lazy_182
 .long lazy_183
 .long lazy_184
 .long lazy_185
.section .rdata,"dr"
.globl _link_names
_link_names:
 .long name_0
 .long name_1
 .long name_2
 .long name_3
 .long name_4
 .long name_5
 .long name_6
 .long name_7
 .long name_8
 .long name_9
 .long name_10
 .long name_11
 .long name_12
 .long name_13
 .long name_14
 .long name_15
 .long name_16
 .long name_17
 .long name_18
 .long name_19
 .long name_20
 .long name_21
 .long name_22
 .long name_23
 .long name_24
 .long name_25
 .long name_26
 .long name_27
 .long name_28
 .long name_29
 .long name_30
 .long name_31
 .long name_32
 .long name_33
 .long name_34
 .long name_35
 .long name_36
 .long name_37
 .long name_38
 .long name_39
 .long name_40
 .long name_41
 .long name_42
 .long name_43
 .long name_44
 .long name_45
 .long name_46
 .long name_47
 .long name_48
 .long name_49
 .long name_50
 .long name_51
 .long name_52
 .long name_53
 .long name_54
 .long name_55
 .long name_56
 .long name_57
 .long name_58
 .long name_59
 .long name_60
 .long name_61
 .long name_62
 .long name_63
 .long name_64
 .long name_65
 .long name_66
 .long name_67
 .long name_68
 .long name_69
 .long name_70
 .long name_71
 .long name_72
 .long name_73
 .long name_74
 .long name_75
 .long name_76
 .long name_77
 .long name_78
 .long name_79
 .long name_80
 .long name_81
 .long name_82
 .long name_83
 .long name_84
 .long name_85
 .long name_86
 .long name_87
 .long name_88
 .long name_89
 .long name_90
 .long name_91
 .long name_92
 .long name_93
 .long name_94
 .long name_95
 .long name_96
 .long name_97
 .long name_98
 .long name_99
 .long name_100
 .long name_101
 .long name_102
 .long name_103
 .long name_104
 .long name_105
 .long name_106
 .long name_107
 .long name_108
 .long name_109
 .long name_110
 .long name_111
 .long name_112
 .long name_113
 .long name_114
 .long name_115
 .long name_116
 .long name_117
 .long name_118
 .long name_119
 .long name_120
 .long name_121
 .long name_122
 .long name_123
 .long name_124
 .long name_125
 .long name_126
 .long name_127
 .long name_128
 .long name_129
 .long name_130
 .long name_131
 .long name_132
 .long name_133
 .long name_134
 .long name_135
 .long name_136
 .long name_137
 .long name_138
 .long name_139
 .long name_140
 .long name_141
 .long name_142
 .long name_143
 .long name_144
 .long name_145
 .long name_146
 .long name_147
 .long name_148
 .long name_149
 .long name_150
 .long name_151
 .long name_152
 .long name_153
 .long name_154
 .long name_155
 .long name_156
 .long name_157
 .long name_158
 .long name_159
 .long name_160
 .long name_161
 .long name_162
 .long name_163
 .long name_164
 .long name_165
 .long name_166
 .long name_167
 .long name_168
 .long name_169
 .long name_170
 .long name_171
 .long name_172
 .long name_173
 .long name_174
 .long name_175
 .long name_176
 .long name_177
 .long name_178
 .long name_179
 .long name_180
 .long name_181
 .long name_182
 .long name_183
 .long name_184
 .long name_185
name_0: .asciz "CloseDriver"
name_1: .asciz "DefDriverProc"
name_2: .asciz "DriverCallback"
name_3: .asciz "DrvClose"
name_4: .asciz "DrvDefDriverProc"
name_5: .asciz "DrvGetModuleHandle"
name_6: .asciz "DrvOpen"
name_7: .asciz "DrvOpenA"
name_8: .asciz "DrvSendMessage"
name_9: .asciz "GetDriverFlags"
name_10: .asciz "GetDriverModuleHandle"
name_11: .asciz "OpenDriver"
name_12: .asciz "OpenDriverA"
name_13: .asciz "PlaySound"
name_14: .asciz "PlaySoundA"
name_15: .asciz "PlaySoundW"
name_16: .asciz "SendDriverMessage"
name_17: .asciz "auxGetDevCapsA"
name_18: .asciz "auxGetDevCapsW"
name_19: .asciz "auxGetNumDevs"
name_20: .asciz "auxGetVolume"
name_21: .asciz "auxOutMessage"
name_22: .asciz "auxSetVolume"
name_23: .asciz "joyConfigChanged"
name_24: .asciz "joyGetDevCapsA"
name_25: .asciz "joyGetDevCapsW"
name_26: .asciz "joyGetNumDevs"
name_27: .asciz "joyGetPos"
name_28: .asciz "joyGetPosEx"
name_29: .asciz "joyGetThreshold"
name_30: .asciz "joyReleaseCapture"
name_31: .asciz "joySetCapture"
name_32: .asciz "joySetThreshold"
name_33: .asciz "mciDriverNotify"
name_34: .asciz "mciDriverYield"
name_35: .asciz "mciExecute"
name_36: .asciz "mciFreeCommandResource"
name_37: .asciz "mciGetCreatorTask"
name_38: .asciz "mciGetDeviceIDA"
name_39: .asciz "mciGetDeviceIDFromElementIDA"
name_40: .asciz "mciGetDeviceIDFromElementIDW"
name_41: .asciz "mciGetDeviceIDW"
name_42: .asciz "mciGetDriverData"
name_43: .asciz "mciGetErrorStringA"
name_44: .asciz "mciGetErrorStringW"
name_45: .asciz "mciGetYieldProc"
name_46: .asciz "mciLoadCommandResource"
name_47: .asciz "mciSendCommandA"
name_48: .asciz "mciSendCommandW"
name_49: .asciz "mciSendStringA"
name_50: .asciz "mciSendStringW"
name_51: .asciz "mciSetDriverData"
name_52: .asciz "mciSetYieldProc"
name_53: .asciz "midiConnect"
name_54: .asciz "midiDisconnect"
name_55: .asciz "midiInAddBuffer"
name_56: .asciz "midiInClose"
name_57: .asciz "midiInGetDevCapsA"
name_58: .asciz "midiInGetDevCapsW"
name_59: .asciz "midiInGetErrorTextA"
name_60: .asciz "midiInGetErrorTextW"
name_61: .asciz "midiInGetID"
name_62: .asciz "midiInGetNumDevs"
name_63: .asciz "midiInMessage"
name_64: .asciz "midiInOpen"
name_65: .asciz "midiInPrepareHeader"
name_66: .asciz "midiInReset"
name_67: .asciz "midiInStart"
name_68: .asciz "midiInStop"
name_69: .asciz "midiInUnprepareHeader"
name_70: .asciz "midiOutCacheDrumPatches"
name_71: .asciz "midiOutCachePatches"
name_72: .asciz "midiOutClose"
name_73: .asciz "midiOutGetDevCapsA"
name_74: .asciz "midiOutGetDevCapsW"
name_75: .asciz "midiOutGetErrorTextA"
name_76: .asciz "midiOutGetErrorTextW"
name_77: .asciz "midiOutGetID"
name_78: .asciz "midiOutGetNumDevs"
name_79: .asciz "midiOutGetVolume"
name_80: .asciz "midiOutLongMsg"
name_81: .asciz "midiOutMessage"
name_82: .asciz "midiOutOpen"
name_83: .asciz "midiOutPrepareHeader"
name_84: .asciz "midiOutReset"
name_85: .asciz "midiOutSetVolume"
name_86: .asciz "midiOutShortMsg"
name_87: .asciz "midiOutUnprepareHeader"
name_88: .asciz "midiStreamClose"
name_89: .asciz "midiStreamOpen"
name_90: .asciz "midiStreamOut"
name_91: .asciz "midiStreamPause"
name_92: .asciz "midiStreamPosition"
name_93: .asciz "midiStreamProperty"
name_94: .asciz "midiStreamRestart"
name_95: .asciz "midiStreamStop"
name_96: .asciz "mixerClose"
name_97: .asciz "mixerGetControlDetailsA"
name_98: .asciz "mixerGetControlDetailsW"
name_99: .asciz "mixerGetDevCapsA"
name_100: .asciz "mixerGetDevCapsW"
name_101: .asciz "mixerGetID"
name_102: .asciz "mixerGetLineControlsA"
name_103: .asciz "mixerGetLineControlsW"
name_104: .asciz "mixerGetLineInfoA"
name_105: .asciz "mixerGetLineInfoW"
name_106: .asciz "mixerGetNumDevs"
name_107: .asciz "mixerMessage"
name_108: .asciz "mixerOpen"
name_109: .asciz "mixerSetControlDetails"
name_110: .asciz "mmGetCurrentTask"
name_111: .asciz "mmTaskBlock"
name_112: .asciz "mmTaskCreate"
name_113: .asciz "mmTaskSignal"
name_114: .asciz "mmTaskYield"
name_115: .asciz "mmioAdvance"
name_116: .asciz "mmioAscend"
name_117: .asciz "mmioClose"
name_118: .asciz "mmioCreateChunk"
name_119: .asciz "mmioDescend"
name_120: .asciz "mmioFlush"
name_121: .asciz "mmioGetInfo"
name_122: .asciz "mmioInstallIOProc16"
name_123: .asciz "mmioInstallIOProcA"
name_124: .asciz "mmioInstallIOProcW"
name_125: .asciz "mmioOpenA"
name_126: .asciz "mmioOpenW"
name_127: .asciz "mmioRead"
name_128: .asciz "mmioRenameA"
name_129: .asciz "mmioRenameW"
name_130: .asciz "mmioSeek"
name_131: .asciz "mmioSendMessage"
name_132: .asciz "mmioSetBuffer"
name_133: .asciz "mmioSetInfo"
name_134: .asciz "mmioStringToFOURCCA"
name_135: .asciz "mmioStringToFOURCCW"
name_136: .asciz "mmioWrite"
name_137: .asciz "mmsystemGetVersion"
name_138: .asciz "sndPlaySoundA"
name_139: .asciz "sndPlaySoundW"
name_140: .asciz "timeBeginPeriod"
name_141: .asciz "timeEndPeriod"
name_142: .asciz "timeGetDevCaps"
name_143: .asciz "timeGetSystemTime"
name_144: .asciz "timeGetTime"
name_145: .asciz "timeKillEvent"
name_146: .asciz "timeSetEvent"
name_147: .asciz "waveInAddBuffer"
name_148: .asciz "waveInClose"
name_149: .asciz "waveInGetDevCapsA"
name_150: .asciz "waveInGetDevCapsW"
name_151: .asciz "waveInGetErrorTextA"
name_152: .asciz "waveInGetErrorTextW"
name_153: .asciz "waveInGetID"
name_154: .asciz "waveInGetNumDevs"
name_155: .asciz "waveInGetPosition"
name_156: .asciz "waveInMessage"
name_157: .asciz "waveInOpen"
name_158: .asciz "waveInPrepareHeader"
name_159: .asciz "waveInReset"
name_160: .asciz "waveInStart"
name_161: .asciz "waveInStop"
name_162: .asciz "waveInUnprepareHeader"
name_163: .asciz "waveOutBreakLoop"
name_164: .asciz "waveOutClose"
name_165: .asciz "waveOutGetDevCapsA"
name_166: .asciz "waveOutGetDevCapsW"
name_167: .asciz "waveOutGetErrorTextA"
name_168: .asciz "waveOutGetErrorTextW"
name_169: .asciz "waveOutGetID"
name_170: .asciz "waveOutGetNumDevs"
name_171: .asciz "waveOutGetPitch"
name_172: .asciz "waveOutGetPlaybackRate"
name_173: .asciz "waveOutGetPosition"
name_174: .asciz "waveOutGetVolume"
name_175: .asciz "waveOutMessage"
name_176: .asciz "waveOutOpen"
name_177: .asciz "waveOutPause"
name_178: .asciz "waveOutPrepareHeader"
name_179: .asciz "waveOutReset"
name_180: .asciz "waveOutRestart"
name_181: .asciz "waveOutSetPitch"
name_182: .asciz "waveOutSetPlaybackRate"
name_183: .asciz "waveOutSetVolume"
name_184: .asciz "waveOutUnprepareHeader"
name_185: .asciz "waveOutWrite"
