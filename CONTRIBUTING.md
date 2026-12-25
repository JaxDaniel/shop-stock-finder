# Contributing

    ./gradlew build                  # compile and test (needs Java 11)
    ./gradlew run                    # start RuneLite with the plugin loaded
    node tools/build-catalog.mjs     # refresh the shop list from the OSRS Wiki

After refreshing the shop list, the server needs the same `catalog.json`, because it only accepts shops and items in it.

To use your own server, change "Server address" in the plugin's Advanced settings.
