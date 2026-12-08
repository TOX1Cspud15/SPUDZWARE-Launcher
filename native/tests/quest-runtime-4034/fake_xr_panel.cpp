extern "C" int fixture_release(int);
#ifndef NO_RELEASE_SYMBOL
extern "C" int spudzware_quest_handoff_launch_panel(int timeout){return fixture_release(timeout);}
#else
extern "C" int fixture_panel_exists(){return fixture_release(0);}
#endif
