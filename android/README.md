# Android prototype

This is an early native Android prototype, not a full port of the desktop application. It currently provides basic refresh, lock, level-up decision state, and text search. Interactive board tiles, composition lookup, traits, positioning, and team planner codes are not yet integrated.

AWS validation: 3/3 `DecisionState` unit tests passed; debug and unsigned release APK builds succeeded. Installation and startup were not tested because the build environment had no device or AVD. The release APK is unsigned and must be signed before direct installation.
