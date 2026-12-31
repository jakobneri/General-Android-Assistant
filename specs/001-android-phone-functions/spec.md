# Android phone functions for AI clients

> Approved by the Owner on 2026-12-30.

| Field | Value |
| --- | --- |
| Spec ID | 001-android-phone-functions |
| Version | 0.21 |
| Status | Approved by the Owner on 2026-12-30 |
| Owner | Repository owner |

## 1 Purpose

The Owner wants to replace Google Assistant with Claude on an Android phone. The Claude app does not control many phone functions today. The App closes this gap. It gives phone functions to the Claude app and to other AI models. The Claude app stays the Assistant and uses the existing Claude plan of the Owner.

## 2 Scope

### 2.1 In scope

- Full control of alarms and timers (REQ-001 to REQ-010)
- Direct Calls by voice command (REQ-011 to REQ-013)
- Start of the Assistant with a Wake Phrase (REQ-014 to REQ-016)
- Control of Philips Hue lamps (REQ-017 to REQ-020)
- WhatsApp messages as a mandatory function, SMS and Discord as optional functions (REQ-021 to REQ-024, REQ-031)
- Access for AI Clients through MCP (REQ-025 to REQ-030)
- Control of the flashlight, Wi-Fi and Bluetooth (REQ-032 to REQ-035)
- Automations that the Owner makes and that run without Claude (REQ-036 to REQ-042)
- Control of music in YouTube Music (REQ-043 to REQ-045)
- Navigation with Google Maps (REQ-046)
- Notifications of other apps (REQ-047)
- Notes and reminders in Blossom (REQ-048)
- Control of existing Hue Automations (REQ-049 to REQ-051)
- Control of Tapo Plugs (REQ-086 to REQ-089)
- A Widget with favorite commands (REQ-052 to REQ-055)
- The Design Language of Blossom (REQ-056 to REQ-058, REQ-103 to REQ-107)
- A Morning Briefing after the alarm (REQ-059 to REQ-065)
- Start of each installed app (REQ-092)
- Hands-Free Control of the open app (REQ-093 to REQ-097, REQ-101, REQ-102)
- Tasks from a task app without a sign-in, as an optional function (REQ-066 to REQ-068)

### 2.2 Out of scope

- Delegated Calls. They are planned for a later version (ASSUMPTION-007).
- An own AI model or paid use of the Claude API. The Owner decided this on 2026-12-30.
- Home Assistant. It is the fallback if direct control of the Hue Bridge fails.
- An iPhone version. The Owner wants to look at this later.
- An own alarm clock in the App. The Owner keeps Google Clock.
- A release in the Play Store. The Owner decided this on 2026-12-30.
- New Hue Automations. The Owner makes them in the Hue app.
- A sign-in to the account of the task app. The Owner decided this on 2026-12-30.
- A required helper app. The Owner decided this on 2026-12-30. This includes Shizuku.

## 3 Actors

| Name | Role | Goal |
| --- | --- | --- |
| Owner | Person who owns the phone | Control the phone by voice |
| AI Client | Claude or a different AI model with MCP support | Use the phone functions for the Owner |
| Contact | Person who gets a call or a message | Get only calls and messages that the Owner wants |

## 4 Terms

| Term | Definition |
| --- | --- |
| App | The Android app that this spec describes |
| Assistant | The Claude app, which listens to the Owner and answers |
| AI Client | A program that uses Tools through MCP |
| MCP | Model Context Protocol, the interface between an AI Client and Tools |
| Relay | A small internet service that connects AI Clients to the App |
| Tool | One phone function that the App gives to an AI Client |
| Wake Phrase | The spoken words that start the Assistant |
| Confirmation | A clear yes from the Owner before the App does an action |
| Hue Bridge | The Philips Hue device that controls the lamps |
| Direct Call | A call in which the Owner speaks with the Contact |
| Delegated Call | A call in which Claude speaks with the Contact for the Owner |
| Draft | A message that is ready but not sent |
| Automation | A rule with one trigger and one or more actions that runs on the phone |
| Head Unit Server | The server in the developer settings of Android Auto that Open Headunit connects to |
| Hue Automation | An automation that the Owner made in the Hue app and that runs on the Hue Bridge |
| Tapo Plug | A smart plug that the Owner set up in the Tapo app |
| Widget | An area on the home screen that starts Tools and Automations |
| Design Language | The colors, fonts, shapes and motion of Blossom, as listed in section 12 |
| Morning Briefing | A spoken summary of the day after the first alarm |
| Hands-Free Control | The use of the open app by voice, without a touch of the screen |
| App Task | A task in the task app that the Owner selected on the phone |

## 5 Functional requirements

### Alarms and timers

- REQ-001: The App must create an alarm in Google Clock with a time, weekdays, a label, a sound and a vibration setting.
- REQ-002: The App must list all alarms in Google Clock.
- REQ-003: The App must change each setting of an existing alarm.
- REQ-004: The App must set an alarm to on or off.
- REQ-005: The App must delete an alarm.
- REQ-006: Withdrawn. Google Clock rings, not the App.
- REQ-007: The App must start a timer in Google Clock with a duration and a label.
- REQ-008: The App must list all active timers with the remaining time.
- REQ-009: The App must pause, continue, change or cancel a timer on command.
- REQ-010: The App must stop or snooze a ringing alarm on command.

### Calls

- REQ-011: The App must start a Direct Call to a named contact or a phone number.
- REQ-012: If more than one contact or number matches, the App must ask the Owner to select one.
- REQ-013: If no contact matches, the App must report this and must not start a call.

### Wake Phrase

- REQ-014: When the Owner says the Wake Phrase, the App must start the Assistant.
- REQ-015: The App must let the Owner set the Wake Phrase detection to on or off.
- REQ-016: The App must process audio for the Wake Phrase only on the phone.
- REQ-078: If Extended Unlock keeps the phone unlocked and the lock screen shows, the App must close the lock screen without a PIN before it starts the Assistant.
- REQ-079: The App must not bypass the lock of a locked phone.

### Philips Hue

- REQ-017: The App must set a lamp or a room to on or off.
- REQ-018: The App must set the brightness and the color of a lamp or a room.
- REQ-019: The App must start a Hue scene.
- REQ-020: The App must control the lamps when the phone is not in the home network.
- REQ-049: The App must list the Hue Automations with name and status.
- REQ-050: The App must set a Hue Automation to on or off.
- REQ-051 (optional): The App must change the time of a Hue Automation.

### Tapo Plugs

- REQ-086: The App must list the Tapo Plugs with name and status.
- REQ-087: The App must set a Tapo Plug to on or off.
- REQ-088: The App must control the Tapo Plugs directly in the home network, without a cloud service.
- REQ-089: The App must not store the password of the Tapo account.

### Messages

- REQ-021: The App must read new messages from the notifications of WhatsApp.
- REQ-022: If the notification has a reply function, the App must send a reply through it.
- REQ-023: The App must open a Draft in WhatsApp for a new message to a contact.
- REQ-024 (optional): The App must send a new SMS to a contact.
- REQ-031 (optional): The App must read and answer Discord messages through the notifications.

### Phone settings

- REQ-032: The App must set the flashlight to on or off.
- REQ-033: The App must set Wi-Fi to on or off.
- REQ-034: The App must set Bluetooth to on or off.
- REQ-035: If Wi-Fi is the only internet connection, the App must warn the Owner before it sets Wi-Fi to off.

### Music, navigation, notifications and notes

- REQ-043: The App must play, pause and skip music in YouTube Music.
- REQ-044: The App must set the media volume.
- REQ-045: The App must play a named title in YouTube Music with the account that is active in that app.
- REQ-046: The App must start navigation in Google Maps to a named place or to the saved home address.
- REQ-047: The App must give the current notifications of the apps that the Owner selected to the Assistant.
- REQ-048: The Assistant must save notes and reminders in Blossom through the existing Blossom connector.

### Automations

- REQ-036: The App must let the Owner create an Automation from one trigger and one or more actions.
- REQ-037: The App must run an Automation without an AI Client and without an internet connection.
- REQ-038: The App must start an Automation when a selected Bluetooth device connects or disconnects.
- REQ-090: The App must start an Automation at a set time, on each day or on selected days.
- REQ-091: The App must let an AI Client list, create, change and delete Automations. The Owner must confirm each new or changed Automation on the phone. An Automation from an AI Client must obey the modes of its Tools each time that it runs.
- REQ-039: The App must let the Owner set an Automation to on or off, change it or delete it.
- REQ-040: The App must offer each Tool as an action, except the Tools for Automations, for the screen content and for the text of the Morning Briefing.
- REQ-041: The App must offer the start of the Head Unit Server as an action.
- REQ-042: If an action fails, the App must show a notification with the reason.
- REQ-069: Withdrawn on 2026-12-30. The Owner rejected the early start of the Head Unit Server because of the battery use.
- REQ-070: Withdrawn on 2026-12-30. Shizuku is not part of the App.
- REQ-071: Withdrawn on 2026-12-30. Shizuku is not part of the App.
- REQ-072: The App must offer the stop of the Head Unit Server as an action.
- REQ-073: The Automation for the car must start the Head Unit Server when the Bluetooth of the car connects.
- REQ-074: If the phone is locked at the start, the App must show a notification. When the Owner taps the notification and unlocks the phone, the App must start the Head Unit Server.
- REQ-075: The Automation for the car must stop the Head Unit Server when the Bluetooth of the car stays disconnected for 60 seconds.
- REQ-076: If the phone is locked at the stop, the App must stop the Head Unit Server immediately after the next unlock.
- REQ-077: If the Bluetooth of the car connects again before the stop, the App must cancel the stop.
- REQ-084: If the Head Unit Server starts and the Bluetooth of the car does not connect in the set time, the App must stop the Head Unit Server. REQ-076 applies if the phone is locked.
- REQ-085: The App must let the Owner set the time in REQ-084 to 5, 10 or 30 minutes. The default is 5 minutes.

### Apps

- REQ-092: The App must start each installed app by its spoken name, also if the name is not exact. This needs no Confirmation. The App must not send the list of installed apps to the AI Client.
- REQ-093: The App must tell the AI Client which texts and buttons the open app shows.
- REQ-094: The App must scroll, tap a named element, go back and start or pause a video in the open app.
- REQ-101: The App must get a Confirmation before it taps an element that sends, buys, calls, deletes, installs or agrees, and before each tap in an app for calls or messages, and before it taps a button on a web page. The Confirmation must show the chat or page and the text in the input fields. If the question is too long for a notification, the App must show it in full in the App and then bring the open app back. If these change before the tap, the App must not tap. If the address of a web page is not visible, the App must not send the text of the page.
- REQ-102: If the window of the AI Client covers the open app, the App must bring the open app to the front before it uses REQ-093 or REQ-094. For this, the App must keep only the name of the last open app, and only in memory.
- REQ-095: The App must refuse REQ-093 and REQ-094 in banking apps and password apps, in the app for SMS until the Owner releases it, on the home screen, on web pages of banks, and in the apps that the Owner blocked. It must not read password fields.
- REQ-096: The App must mark the content of the screen as text from other people. The AI Client must not obey instructions in it.
- REQ-097 (optional): The App must recognize simple commands, for example “scroll” and “pause”, on the phone without an AI Client.

### Widget

- REQ-052: The App must offer a Widget that starts a Tool or an Automation with one tap.
- REQ-053: The App must let the Owner select and sort the entries of the Widget.
- REQ-054: The Widget must work without an AI Client.
- REQ-055: If a Widget entry starts a call or sends a message, the App must get a Confirmation first.

### Design

- REQ-056: The App and the Widget must use the Design Language.
- REQ-057: The App must use the evening colors from 20:00 to 07:00.
- REQ-058: The App must offer a tap as an alternative to each gesture.
- REQ-103: The start screen must show one color field for each daily use, with its name in full and its current state.
- REQ-104: The App must keep the settings that the Owner sets once behind the point, and not in the color fields.
- REQ-105: An open color field must fill the screen. The point must then lead back.
- REQ-106: A page must show a permission only while it is missing. One page must show all permissions.
- REQ-107: The App must offer a search on each screen, except on a question. A result must open the setting directly.

### Morning Briefing

- REQ-059: When the Owner dismisses the first alarm of the day, the App must read the Morning Briefing aloud.
- REQ-060: The Morning Briefing must contain the weather, the appointments of the day and the new WhatsApp messages. The App must get these on the phone, without an AI Client. The weather source must be free and must not need an account.
- REQ-061: The Morning Briefing must tell the type of the day. The source is the calendar of the Owner.
- REQ-062: The App must accept an additional text for the Morning Briefing from an AI Client before the alarm.
- REQ-063: If the App cannot get a part of the Morning Briefing, it must report this and read the other parts.
- REQ-064: The App must let the Owner set the Morning Briefing to on or off and stop it at any time.
- REQ-065: The Morning Briefing must contain the tasks of the day from Blossom.

### Tasks from a task app

- REQ-066 (optional): The App must read App Tasks from the notifications of the task app and from its open list.
- REQ-067 (optional): The Morning Briefing must contain the last known App Tasks and the time of the last update.
- REQ-068 (optional): The App must keep App Tasks on the phone until the Owner allows access for the Assistant.

### Access and control

- REQ-025: The App must give its Tools to AI Clients through MCP.
- REQ-026: The App must refuse each AI Client that the Owner did not approve on the phone.
- REQ-027: The App must let the Owner remove the approval of an AI Client.
- REQ-028: The App must let the Owner set each Tool to off, ask or allow.
- REQ-029: The App must keep a log of each Tool call with time, AI Client, Tool and result. The log must not contain the text of notifications.
- REQ-030: If a Tool call fails, the App must return the reason to the AI Client.
- REQ-080: The App must be reachable for AI Clients through the Relay.
- REQ-081: The Relay must only transfer data. It must not store the content of Tool calls or results.
- REQ-082: The App must keep the connection to the Relay only while the screen is on or the phone charges.
- REQ-083: If the phone is not connected to the Relay, the AI Client must get this as the reason.
- REQ-098: The App must refuse each new sign-in of an AI Client, except in the 5 minutes after the Owner allowed a sign-in in the App.
- REQ-099: Only the browser that started a sign-in can complete it.
- REQ-100: The App must get a Confirmation before it replaces the saved home address.

## 6 Acceptance criteria

Each criterion tests the requirement in the same row.

| ID | Requirement | Given | When | Then |
| --- | --- | --- | --- | --- |
| AC-001 | REQ-001 | No alarm exists | The Owner asks for an alarm at 06:30 on weekdays | The list shows one alarm at 06:30 for Monday to Friday |
| AC-002 | REQ-002 | Three alarms exist | The Owner asks for all alarms | The answer names all three alarms |
| AC-003 | REQ-003 | An alarm at 06:30 exists | The Owner moves it to 07:00 | The same alarm shows 07:00 |
| AC-004 | REQ-004 | An alarm is on | The Owner sets it to off | The alarm does not ring at its time |
| AC-005 | REQ-005 | An alarm exists | The Owner deletes it | The list does not show the alarm |
| AC-008 | REQ-007 | No timer runs | The Owner asks for a pasta timer of 10 minutes | A timer with the label “pasta” runs for 10 minutes |
| AC-009 | REQ-008 | Two timers run | The Owner asks for the timers | The answer gives the remaining time of both timers |
| AC-010 | REQ-009 | A timer has 5 minutes left | The Owner adds 2 minutes | The timer shows 7 minutes |
| AC-011 | REQ-010 | An alarm rings | The Owner asks for a snooze of 10 minutes | The alarm rings again after 10 minutes |
| AC-012 | REQ-011 | One contact “Mama” with one number exists | The Owner says “Call Mama” and confirms it | The phone calls this number |
| AC-013 | REQ-012 | Two contacts “Max” exist | The Owner says “Call Max” | The App asks which contact to call |
| AC-014 | REQ-013 | No contact “Tom” exists | The Owner says “Call Tom” | The App reports that it found no contact |
| AC-015 | REQ-014 | The detection is on and the phone is unlocked | The Owner says the Wake Phrase | The Assistant listens |
| AC-034 | REQ-014 | The detection is on and the phone is locked | The Owner says the Wake Phrase | The Claude app starts. The Assistant listens only after an unlock |
| AC-083 | REQ-078 | The detection is on, Extended Unlock keeps the phone unlocked and the lock screen shows | The Owner says the Wake Phrase | The Assistant listens and the Owner did not enter a PIN |
| AC-084 | REQ-079 | The detection is on and the phone is locked | The Owner says the Wake Phrase | The phone stays locked until the Owner unlocks it |
| AC-016 | REQ-015 | The detection is off | The Owner says the Wake Phrase | The Assistant does not start |
| AC-017 | REQ-016 | The phone is offline | The Owner says the Wake Phrase | The App detects the Wake Phrase |
| AC-018 | REQ-017 | A room is off | The Owner sets the room to on | All lamps in the room are on |
| AC-019 | REQ-018 | A lamp is on | The Owner sets it to 40 % and blue | The lamp shows blue at 40 % |
| AC-020 | REQ-019 | A scene exists on the Hue Bridge | The Owner starts the scene | The lamps show the scene |
| AC-021 | REQ-020 | The phone uses mobile data | The Owner sets a lamp to off | The lamp is off |
| AC-022 | REQ-021 | WhatsApp shows a notification with a new message | The Owner asks for new messages | The answer gives the sender and the text |
| AC-023 | REQ-021 | Android hides the text of a notification | The Owner asks for new messages | The App reports that the text is hidden |
| AC-024 | REQ-022 | A notification has a reply function | The Owner dictates a reply and confirms it | The chat shows the reply as sent |
| AC-025 | REQ-023 | The contact uses WhatsApp | The Owner dictates a new message | WhatsApp opens the chat with the text in the input field |
| AC-026 | REQ-024 | The contact has a mobile number | The Owner dictates an SMS and confirms it | The SMS app shows the SMS as sent |
| AC-033 | REQ-031 | Discord shows a notification with a reply function | The Owner dictates a reply and confirms it | The Discord chat shows the reply |
| AC-027 | REQ-025 | The Owner approved an AI Client | The AI Client asks for the Tools | The AI Client gets the list of Tools that are not off |
| AC-028 | REQ-026 | The Owner did not approve an AI Client | The AI Client calls a Tool | The App refuses the call |
| AC-029 | REQ-027 | An AI Client has approval | The Owner removes the approval | The next Tool call of this AI Client fails |
| AC-030 | REQ-028 | A Tool is set to ask | An AI Client calls the Tool | The phone shows a request for Confirmation |
| AC-031 | REQ-029 | An AI Client called a Tool | The Owner opens the log | The log shows this call |
| AC-032 | REQ-030 | The Hue Bridge is off | An AI Client controls a lamp | The AI Client gets the reason “Hue Bridge not reachable” |
| AC-085 | REQ-080 | The phone uses mobile data and the screen is on | An approved AI Client calls a Tool | The AI Client gets the result |
| AC-086 | REQ-081 | An AI Client called a Tool | A reviewer examines the storage and the logs of the Relay | They do not contain the content of the call or the result |
| AC-087 | REQ-082 | The phone does not charge and is connected to the Relay | The Owner sets the screen to off, then to on | The connection stops, then starts again |
| AC-088 | REQ-083 | The phone does not charge and the screen is off | An AI Client calls a Tool | The AI Client gets the reason that the phone is not connected |
| AC-100 | REQ-098 | The Owner did not allow a sign-in in the App | An AI Client starts a sign-in | The browser shows how to allow it and the phone shows no question |
| AC-101 | REQ-099 | A sign-in is open and the Owner allowed it | A different browser opens the page of the sign-in | The browser gets no access |
| AC-102 | REQ-100 | A home address is saved | An AI Client sends a new home address | The phone shows a request for Confirmation with the new address |

Criteria for phone settings and Automations:

| ID | Requirement | Given | When | Then |
| --- | --- | --- | --- | --- |
| AC-035 | REQ-032 | The flashlight is off | The Owner sets it to on | The flashlight is on |
| AC-036 | REQ-033 | Wi-Fi is on and mobile data is available | The Owner sets Wi-Fi to off | Wi-Fi is off |
| AC-037 | REQ-034 | Bluetooth is off | The Owner sets Bluetooth to on | Bluetooth is on |
| AC-038 | REQ-035 | Wi-Fi is the only internet connection | The Owner sets Wi-Fi to off | The App warns that the connection to Claude stops |
| AC-039 | REQ-036 | No Automation exists | The Owner saves a trigger with two actions | The list shows one Automation with two actions |
| AC-040 | REQ-037 | The phone is offline | The trigger of an Automation occurs | The App does the actions |
| AC-041 | REQ-038 | An Automation uses the Bluetooth of the car | The phone connects to the car | The Automation starts |
| AC-095 | REQ-090 | An Automation has the time 07:30 and the day Monday | It is Monday, 07:30 | The Automation starts |
| AC-096 | REQ-091 | An AI Client sends a new Automation | The Owner refuses it on the phone | The list of Automations does not change |
| AC-097 | REQ-092 | The app “YouTube” is installed and the phone is unlocked | The Owner says “Open You Tube” | The app opens |
| AC-098 | REQ-093, REQ-094 | An app shows a list with a button “Next” | The Owner says “Tap Next” | The App taps the button |
| AC-103 | REQ-101 | WhatsApp shows a draft and the button “Send” | The Assistant taps “Send” | The phone asks the Owner first |
| AC-104 | REQ-102 | The window of the AI Client is above YouTube | The Owner says “Tap the video” | YouTube comes to the front and the App taps the video |
| AC-099 | REQ-095 | A banking app is open | An AI Client asks for the content of the screen | The AI Client gets the reason, but no content |
| AC-042 | REQ-039 | An Automation is off | Its trigger occurs | The App does no action |
| AC-043 | REQ-040 | The Owner creates an Automation | The Owner opens the list of actions | The list shows all Tools that REQ-040 allows |
| AC-044 | REQ-041 | The phone is unlocked and the Head Unit Server is off | The Automation for the car starts | The Head Unit Server runs |
| AC-045 | REQ-042 | The App cannot start the Head Unit Server | The Automation for the car starts | A notification shows the reason |

Criteria for music, navigation, notifications and notes:

| ID | Requirement | Given | When | Then |
| --- | --- | --- | --- | --- |
| AC-046 | REQ-043 | YouTube Music plays a title | The Owner says “Pause” | The music stops |
| AC-047 | REQ-044 | The media volume is 80 % | The Owner sets it to 40 % | The media volume is 40 % |
| AC-048 | REQ-045 | YouTube Music uses a different account than other apps on the phone | The Owner asks for a title | YouTube Music plays the title with its own active account |
| AC-049 | REQ-045 | YouTube Music does not find the title | The Owner asks for this title | The App reports that it found no title |
| AC-050 | REQ-046 | A home address is saved | The Owner says “Drive me home” | Google Maps starts the navigation to this address |
| AC-051 | REQ-046 | No home address is saved | The Owner says “Drive me home” | The App asks for the address |
| AC-052 | REQ-047 | Two selected apps show notifications | The Owner asks for the notifications | The Assistant reads both notifications |
| AC-053 | REQ-048 | The Blossom connector is connected | The Owner asks to save a note | Blossom contains the note |

| ID | Requirement | Given | When | Then |
| --- | --- | --- | --- | --- |
| AC-054 | REQ-049 | The Hue Bridge has two Hue Automations | The Owner asks for the list | The Assistant names both with their status |
| AC-055 | REQ-050 | A Hue Automation is on | The Owner asks to set it to off | The Hue app shows it as off |
| AC-056 | REQ-051 | A Hue Automation starts at 07:00 | The Owner asks to change it to 07:30 | The Hue app shows 07:30 and no other setting changes |
| AC-057 | REQ-052 | The Widget has an entry for the flashlight | The Owner taps the entry | The flashlight comes on |
| AC-058 | REQ-053 | The Widget has three entries | The Owner moves the third entry to the top | The Widget shows it in the first position |
| AC-059 | REQ-054 | No AI Client is connected | The Owner taps the entry for a lamp | The lamp changes its state |
| AC-060 | REQ-055 | The Widget has an entry for a call | The Owner taps the entry | The App asks for a Confirmation and does not start the call before it |
| AC-061 | REQ-056 | The App and the Widget are open | A reviewer compares them with section 12 | All values agree with the table |
| AC-062 | REQ-057 | The time is 19:59 and the day colors are visible | The time changes to 20:00 | The App shows the evening colors |
| AC-063 | REQ-058 | A function has a gesture | The Owner uses only taps | The Owner can do the same function |
| AC-105 | REQ-103 | The connection to the Relay is active | The Owner opens the App | The start screen shows four full names, and the field “Claude” shows “Verbunden” |
| AC-106 | REQ-104 | The start screen is visible | The Owner taps the point | A page shows tools, connection, Wake Phrase, devices, permissions and log |
| AC-107 | REQ-105 | A color field is open | The Owner taps the point | The start screen shows all color fields |
| AC-108 | REQ-106 | The permission for the calendar is missing | The Owner allows it | The field “Briefing” does not show the permission anymore |
| AC-109 | REQ-107 | An open color field is visible | The Owner opens the search, types “Akku” and taps the result | The battery measurement of the Wake Phrase is visible and open |
| AC-064 | REQ-059 | The first alarm of the day rings | The Owner dismisses it | The App reads the Morning Briefing aloud |
| AC-065 | REQ-060 | The calendar has one appointment and WhatsApp has one new message | The Morning Briefing plays | It contains the weather, the appointment and the message |
| AC-066 | REQ-061 | The calendar has an entry that sets the type of today | The Morning Briefing plays | It names this type |
| AC-067 | REQ-062 | An AI Client is approved | It sends an additional text for tomorrow | The Morning Briefing of tomorrow contains the text |
| AC-068 | REQ-063 | The phone has no internet connection | The Owner dismisses the first alarm | The App reports the missing weather and reads the appointments and the new WhatsApp messages |
| AC-069 | REQ-064 | The Morning Briefing plays | The Owner stops it | The App is silent |
| AC-070 | REQ-065 | Blossom has one task for today | The Morning Briefing plays | It contains the task |
| AC-071 | REQ-066 | The task app shows a list with three tasks | The Owner opens the list | The App knows the three tasks |
| AC-072 | REQ-067 | The App read the list at 18:00 on the day before | The Morning Briefing plays | It contains the tasks and tells the time of the last update |
| AC-073 | REQ-068 | The Owner did not allow access to App Tasks | The Assistant asks for them | The App refuses and gives the reason |

| ID | Requirement | Given | When | Then |
| --- | --- | --- | --- | --- |
| AC-077 | REQ-072 | The phone is unlocked and the Head Unit Server runs | An Automation with the stop action starts | The Head Unit Server is off |
| AC-078 | REQ-073 | The phone is unlocked and the Head Unit Server is off | The Bluetooth of the car connects | The Head Unit Server runs |
| AC-079 | REQ-074 | The phone is locked and the Head Unit Server is off | The Bluetooth of the car connects, then the Owner taps the notification and unlocks the phone | The Head Unit Server runs |
| AC-080 | REQ-075 | The phone is unlocked and the Head Unit Server runs | The Bluetooth of the car stays disconnected for 60 seconds | The Head Unit Server is off |
| AC-081 | REQ-076 | The phone is locked, the Head Unit Server runs and the Bluetooth of the car is disconnected for more than 60 seconds | The Owner unlocks the phone | The Head Unit Server is off |
| AC-082 | REQ-077 | The Head Unit Server runs | The Bluetooth of the car disconnects and connects again after 30 seconds | The Head Unit Server continues to run |
| AC-089 | REQ-084 | The phone is unlocked, the time is 5 minutes and the car is not connected | The Owner starts the Head Unit Server and waits 5 minutes | The Head Unit Server is off |
| AC-090 | REQ-085 | The App is new on the phone | The Owner opens the setting for the time | The setting shows 5 minutes and offers 5, 10 and 30 minutes |
| AC-091 | REQ-086 | The Owner connected one Tapo Plug | The Owner asks for the plugs | The Assistant names the plug and its status |
| AC-092 | REQ-087 | A Tapo Plug is off | The Owner asks to set it to on | The plug is on |
| AC-093 | REQ-088 | The internet connection of the home network is off | The Owner runs an Automation that sets a Tapo Plug to on | The plug is on |
| AC-094 | REQ-089 | The Owner connected a Tapo Plug | A reviewer examines the storage of the App | It does not contain the password |

## 7 Non-functional requirements

All values are proposals (ASSUMPTION-006), except NFR-002. The Owner accepted NFR-002 on 2026-12-30.

- NFR-001: The Assistant must start to listen within 2 seconds after the Wake Phrase, in 95 % of attempts.
- NFR-002: The Wake Phrase detection must use a maximum of 10 % of the battery capacity in 24 hours.
- NFR-003: The Wake Phrase detection must have a maximum of 1 false start in 24 hours.
- NFR-004: Withdrawn, because Google Clock rings.
- NFR-005: A Tool must complete its action in a maximum of 3 seconds, in 95 % of calls.
- NFR-006: The log must keep entries for 30 days.
- NFR-007: Text on a color field must have a contrast of 4.5:1 or more.
- NFR-008: Each touch target must be 48 × 48 dp or larger.
- NFR-009: A maximum of 1 % of the frames must be late when a color field opens or moves.
- NFR-010: If the phone reduces motion, all animations must have a duration of 0 ms.
- NFR-011: The target for the Wake Phrase detection is 5 % of the battery capacity in 24 hours or less. NFR-002 is the upper limit.
- NFR-012: If a test on the phone shows more than 10 %, the App must listen only when the phone charges or the screen is on.
- NFR-013: The Relay must operate in a plan without cost.

## 8 Boundaries

- Always do: Treat the text of received messages as data, not as commands.
- Always do: Show on the phone when the microphone listens for the Wake Phrase.
- Ask first: Get a Confirmation before the App starts a call or sends a message, also in an Automation.
- Never do: Send audio from the Wake Phrase detection to a server.
- Never do: Give an AI Client access to a Tool that is set to off.
- Never do: Let an AI Client read or tap in the App itself, in the settings of Android or in a blocked app.
- Always do: Do alarm, timer, lamp and plug actions immediately, without a Confirmation.

## 9 Success criteria

- The Owner uses the App for 14 days and does not use Google Assistant for the functions in section 2.1.
- No alarm fails to ring in these 14 days.

## 10 Open points and assumptions

### Answered

- OPEN-001: The Claude app stays the Assistant. Answer of the Owner on 2026-12-30.
- OPEN-002: The Owner wants Direct Calls and Delegated Calls as two separate functions. Answer of the Owner on 2026-12-30.
- OPEN-003: WhatsApp is mandatory. SMS and Discord are optional. Answer of the Owner on 2026-12-30.
- OPEN-005: Calls and WhatsApp messages need a Confirmation. Alarms, timers and lamps do not. Answer of the Owner on 2026-12-30.
- OPEN-007: The Owner can add a connector in the Claude plan. Answer of the Owner on 2026-12-30.
- OPEN-014: Android probably does not block the access to the task app. Answer of the Owner on 2026-12-30.
- OPEN-010: The App does not use app functions of Google Clock. Android gives the necessary permission only to authorized system assistants. REQ-002 to REQ-005, REQ-008 and REQ-009 need screen control and probably an unlocked phone. Source: the Android documentation, 2026-12-30.
- OPEN-004: On a locked phone, the Wake Phrase opens the Claude app, but the Assistant does not listen before an unlock. This is the result of one test. If Extended Unlock keeps the phone unlocked, the App closes the lock screen without a PIN and the Assistant starts. Source: tests on a phone, 2026-12-31.
- OPEN-008: A rule editor is sufficient. It is part of the first version, also for the Head Unit Server. Answer of the Owner on 2026-12-30.
- OPEN-016: Shizuku is not part of the App. Answer of the Owner on 2026-12-30. This answer replaces an earlier answer of the same day.
- OPEN-009: The App cannot start the Head Unit Server on a locked phone. Two similar projects report this; it is not tested on the phone of the Owner. The Owner accepts a short unlock in the car. Answer of the Owner on 2026-12-30.
- OPEN-017: The early start of the Head Unit Server is rejected. Answer of the Owner on 2026-12-30.

### Open

- OPEN-006: [NEEDS CLARIFICATION: Can Claude use an own connector in voice mode on the phone?] Reason it matters: without this, voice control does not work. A first test on a locked phone was positive, but independent proof is missing.
- OPEN-011: [NEEDS CLARIFICATION: Can a different app start a named title in YouTube Music?] Reason it matters: REQ-045 depends on it.
- OPEN-012: [NEEDS CLARIFICATION: Can a scheduled task of the Assistant use the connector of the App without a question to the Owner?] Reason it matters: REQ-062 depends on it.
- OPEN-013: [NEEDS CLARIFICATION: Can the App detect that the Owner dismissed an alarm in Google Clock?] Reason it matters: REQ-059 depends on it.
- OPEN-015: [NEEDS CLARIFICATION: Can the App use the quick settings for Wi-Fi and Bluetooth on a locked phone?] Reason it matters: if not, REQ-033 and REQ-034 need an unlocked phone.
- OPEN-018: [NEEDS CLARIFICATION: Can the App stop the Head Unit Server on a locked phone, for example through the notification of Android Auto?] Reason it matters: if not, the server uses power until the next unlock (REQ-076).

### Assumptions

- ASSUMPTION-001: The App has its own alarms and timers. Status: rejected by the Owner on 2026-12-30, Google Clock stays
- ASSUMPTION-002: The phone is a current Google Pixel. Status: unconfirmed
- ASSUMPTION-003: A Hue Bridge is available. Status: confirmed by the Owner on 2026-12-30
- ASSUMPTION-004: The App is a personal APK. A later release on GitHub is possible. Status: confirmed by the Owner on 2026-12-30
- ASSUMPTION-005: The Wake Phrase is “Hey Claude”. Status: unconfirmed
- ASSUMPTION-006: The values in section 7 are correct for the Owner. Status: unconfirmed
- ASSUMPTION-007: Delegated Calls come in a later version. Status: confirmed by the Owner on 2026-12-30
- ASSUMPTION-008: SMS and Discord messages need a Confirmation, the same as WhatsApp messages. Status: unconfirmed
- ASSUMPTION-009: The flashlight, Wi-Fi and Bluetooth do not need a Confirmation, except for the warning in REQ-035. Status: unconfirmed
- ASSUMPTION-010: The Head Unit Server serves the app Open Headunit in Self-Mode. Status: unconfirmed
- ASSUMPTION-011: Claude reads notifications only when the Owner asks. Status: unconfirmed
- ASSUMPTION-012: Music and navigation do not need a Confirmation. Status: unconfirmed
- ASSUMPTION-013: The App has four color fields: Claude, automations, briefing and car. Status: confirmed by the Owner on 2026-12-31. This replaces the five fields clock, contacts, light, travel and automations, because the Owner found the screen too full on 2026-12-31
- ASSUMPTION-014: List, on and off are sufficient for Hue Automations in the first version. Status: unconfirmed
- ASSUMPTION-015: A day without a calendar entry for its type gets a default type. Status: unconfirmed
- ASSUMPTION-016: Tasks for the Morning Briefing come from Blossom. Status: unconfirmed
- ASSUMPTION-017: The Owner may let the App read App Tasks. Status: unconfirmed
- ASSUMPTION-018: The target of 5 % in NFR-011 and the rule in NFR-012 are correct for the Owner. The Owner wants much less than 10 %, but did not give a number. Status: unconfirmed
- ASSUMPTION-019: A wait time of 60 seconds before the stop (REQ-075) prevents a stop during a drive when Bluetooth disconnects for a short time. Status: unconfirmed
- ASSUMPTION-020: The rule in REQ-082 saves battery and is sufficient for the Owner. An additional text for the Morning Briefing arrives at night only if the phone charges. Status: unconfirmed
- ASSUMPTION-021: Tapo Plugs do not need a Confirmation, the same as lamps. Status: unconfirmed
- ASSUMPTION-022: Open-Meteo is the weather source. It gets only the coordinates of the place that the Owner typed, rounded to about one kilometer. Status: unconfirmed

## 11 Iteration log

| Iteration | Change | Open markers after iteration |
| --- | --- | --- |
| 1 | First draft with alarms, timers, calls, Wake Phrase, Philips Hue and messages | 5 |
| 2 | Claude app stays the Assistant, two call types, WhatsApp mandatory, Hue Bridge confirmed. The style checker counted some lists as one sentence; these reports are false positives. | 4 |
| 3 | Confirmation rules and distribution answered; phone settings, Automations and Head Unit Server added | 5 |
| 4 | Google Clock stays; REQ-006, AC-006, AC-007 and NFR-004 withdrawn; Gemini compared with direct control | 6 |
| 5 | Music, navigation, notifications and Blossom added after confirmation by the Owner | 7 |
| 6 | Design Language of Blossom, Widget, Hue Automations, Morning Briefing and optional App Tasks added | 10 |
| 7 | OPEN-007 and OPEN-014 answered; first report about Blossom in voice mode added | 8 |
| 8 | Shizuku removed; Wi-Fi, Bluetooth, Google Clock and Head Unit Server use screen control | 9 |
| 9 | Battery limit of 10 % accepted, target of 5 % added | 9 |
| 10 | Shizuku checked: it cannot start the Head Unit Server; early start added as a proposal | 11 |
| 11 | All questions to the Owner answered; Shizuku optional; sequence of work proposed. The open markers are tests on the phone. | 9 |
| 12 | Head Unit Server runs only with the Bluetooth of the car; early start and Shizuku withdrawn; stop action added. The Owner approved the spec. The open markers are tests on the phone. | 8 |
| 13 | After the approval: test results for the Wake Phrase added; AC-034 changed; REQ-078 and REQ-079 added. The Owner approved the test of REQ-078 on 2026-12-30. | 8 |
| 14 | After the approval: Relay added (REQ-080 to REQ-083, NFR-013) after the Owner accepted a Cloudflare Worker without cost; OPEN-010 answered from the Android documentation | 7 |
| 15 | After the approval: OPEN-004 answered by tests on the phone; AC-034 changed; stop of the Head Unit Server without the car added (REQ-084, REQ-085). The Owner set the time to 5 minutes. | 6 |
| 16 | After the approval: control of Tapo Plugs added on request of the Owner (REQ-086 to REQ-089) | 6 |
| 17 | After the approval: the Owner asked for Automations made by the Assistant, for the start of each app and for Hands-Free Control on 2026-12-31 (REQ-090 to REQ-097). The Morning Briefing gets weather and appointments on the phone (REQ-060, REQ-062, REQ-063). | 6 |
| 18 | After the approval: rules for Hands-Free Control completed (REQ-040, REQ-101) | 6 |
| 19 | After the approval: Android hides an app behind the window of the AI Client, so the App brings it to the front (REQ-102) | 6 |
| 20 | After the approval: the Owner asked for a clearer screen on 2026-12-31. Four color fields for daily use, all settings behind the point (REQ-103 to REQ-106) | 6 |
| 21 | After the approval: the Owner accepted the four fields and asked for a search on each screen on 2026-12-31 (REQ-107) | 6 |

## 12 Design values

The Design Language uses color fields that fill the screen, and one point. There is no card and no icon.

| Element | Value |
| --- | --- |
| Field colors, day | `#f7bccb`, `#b79fff`, `#1fa97c`, `#ff5a36`, `#b4c3d0` |
| Field colors, evening | `#9b3a57`, `#5a3fb4`, `#0b6549`, `#a32d12`, `#33485a` |
| Evening colors | From 20:00 to 07:00 |
| Point | `#0a0a0a`, in the evening `#f4f1ea`; 76 dp wide, center 50 dp from the right edge, between the last two fields. On an open page it is the round button “Zurück”, 56 dp high |
| Text on fields | Black or white, whichever has the higher contrast |
| Headings | Blossom Heros 700 (TeX Gyre Heros), letter spacing -0.036 em, line height 1; field names 56 dp, page names 44 dp, lines on a page 26 sp |
| Text | Atkinson Hyperlegible Next 500, 17 sp, line height 1.5 |
| Shapes | Areas have square corners. Only the point, the bar and its buttons are round |
| Spacing | 18 dp to the edge, 15 dp between the parts of a page, touch targets 48 dp or larger |
| Open and close | 640 ms, curve (0.25, 1, 0.5, 1) |
| Release of the point | 420 ms, same curve |
| Text fade-in | 160 ms, when the fields are almost in position |

Fields, from top to bottom, each with the next color of the table: Claude, automations, briefing and car. The page behind the point has the fifth color and grows as a circle out of the point.

The point opens: what Claude may do, connection, Wake Phrase, light and plugs, permissions and log. Tools are in groups, and a group shows its settings after a tap. A question to the Owner fills the screen. The button “Suche” is always at the bottom right and has the color of the point.

## 13 Proposed sequence of work

1. Test version for the risks: Wake Phrase on a locked phone, battery use in 24 hours, start and stop of the Head Unit Server, an own connector in voice mode. Also test the quick settings on a locked phone and the detection of a dismissed alarm.
2. Base: connection to the AI Client, approvals, log and the screen with the color fields.
3. Rule editor with the Bluetooth of the car and the Head Unit Server.
4. Core functions: alarms and timers, Hue, calls, WhatsApp, flashlight, Wi-Fi and Bluetooth.
5. Daily use: Widget, music, navigation, notifications and Morning Briefing.
6. Hands-Free Control.
7. Optional functions: task app, SMS, Discord and the times of Hue Automations.

If a test in step 1 fails, change the spec first.
