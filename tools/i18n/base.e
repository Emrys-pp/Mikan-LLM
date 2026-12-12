321|theme_light|Light
322|theme_dark|Dark
323|setting_new_chat_on_start|Start a new chat on launch
324|setting_new_chat_on|Every launch starts from a blank chat. Older chats stay in history
325|setting_new_chat_off|Reopens the last conversation so you can carry on
326|setting_autoload|Load the last model on launch
327|setting_autoload_on|Loads the model you used last into memory right away, ready to answer. Only that one
328|setting_autoload_off|Uses no memory at launch. Load a model from the Models tab when you need it
329|setting_plan_steps|Default deep-think steps
330|settings_security|Security and performance
331|setting_secure_screen|Block in-app screenshots
332|setting_secure_on|Screenshots are blocked, screen recordings are black and the content is hidden from Recents
333|setting_secure_off|Screenshots work normally while this is off
334|setting_extreme|Extreme mode
335|setting_extreme_on|Stops other apps before generating, to give the memory to the model
336|setting_extreme_off|Leaves other apps alone while off
337|extreme_shell_ready|The shell channel is ready. Apps that are switched off will not be stopped.
338|extreme_shell_missing|No shell channel yet. Tap "Wireless debugging" to pair and connect.
339|adb_wireless|Wireless debugging
340|setting_adb_auto|Reconnect when the app opens
341|setting_adb_auto_on|Finds the port and reconnects by itself on every launch
342|setting_adb_auto_off|Starts disconnected. Connect manually through "Wireless debugging"
343|setting_stop_method|How to stop apps
344|stop_force_stop|Force stop
345|stop_disable|Disable (stronger)
346|stop_force_stop_desc|Force stop is enough. The system restarts the app when needed and notifications are unaffected.
347|stop_disable_desc|Disable also blocks automatic restarts, but everything is restored as soon as generation ends, or the next time the app opens after a crash.
348|settings_web|Web client
349|setting_web_sync|Save web chats to this device
350|setting_web_sync_on|Chats from the browser appear in the conversation list here, so both sides see them
351|setting_web_sync_off|The web client is for one-off questions and keeps no history
352|setting_web_think|The web client also has "Deep think". Its step count is chosen on the web page.
353|settings_voice|Voice input
354|setting_voice_enable|Enable voice input
355|setting_voice_enable_desc|When off, the microphone disappears from the input box and the speech library is not loaded
356|setting_voice_howto|Press and hold the microphone to talk, release to insert the text. Slide up while holding, then release, to cancel.
357|voice_mode_auto|Auto
358|voice_mode_system|System
359|voice_mode_offline|Offline
360|voice_mode_system_desc|System recognition only (the device's own speech service). Faster, but most Chinese-brand phones need a network connection
361|voice_mode_offline_desc|Local Whisper only, works offline. Transcription is slower than the system service, but the audio never leaves the device
362|voice_mode_auto_desc|Uses system recognition when online, and switches to local Whisper when offline or when the system reports a network error
363|setting_voice_send|Send on release
364|setting_voice_send_desc|When off, the text is only inserted into the input box so you can edit it before sending
365|voice_offline_models|Offline speech models
366|state_installed|Installed
367|voice_models_hint|When both are installed, the larger one is preferred. Speak one or two sentences at a time. Recognition speed depends on the audio length.
368|settings_background|Background
369|setting_battery|Battery optimization
370|setting_battery_desc|Set this app to "Unrestricted" so the API and long answers are not frozen when the screen is locked or the app is in the background
371|settings_answer_style|Answer style
372|style_brief|Brief
373|style_standard|Standard
374|style_brief_desc|One or two sentences only, fast, good for quick lookups. Max output is set to 512 automatically.
375|style_detailed_desc|Conclusion first, then points in detail, good for writing. Max output is set to 2048 automatically, which is slower.
376|style_standard_desc|A complete answer: conclusion first, then two more sentences. This is the default, with max output 1024.
377|style_hint|When a small model answers too briefly, the prompt is usually the reason, not the model: it was told to be "brief". Try Standard or Detailed.
378|settings_performance|Performance
379|setting_context|Context length
380|setting_threads|Inference threads
381|setting_mem_limit|Memory limit
382|mem_unlimited|Unlimited
383|speed_over_limit|Over the limit
384|speed_need_model|No model yet. Load one from the Models tab after downloading
385|speed_estimate|About %.1f GB of memory · estimated %s
386|settings_generation|Generation parameters
387|setting_temperature|Temperature
388|setting_repeat_penalty|Repeat penalty
389|setting_max_tokens|Max output
390|settings_system_prompt|System prompt
391|prompt_hint|Set the model's role and answer style
392|prompt_saved|Saved. It takes effect from the next turn
393|action_restore_defaults|Restore defaults
394|settings_web_search|Web search
395|engine_bing_desc|Bing result pages. No key needed and reachable from mainland China. Retries once if parsing fails.
396|engine_searxng_desc|Enter your own SearXNG address and enable the json format in its settings.yml.
