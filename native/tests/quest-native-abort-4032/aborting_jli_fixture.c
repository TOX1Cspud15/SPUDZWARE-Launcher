#include <assert.h>
#include <string.h>
#include <stdlib.h>
/* Controlled HOST abort proves production SPUDZWARE does not consume SIGABRT.
 * This is not evidence about the headset's invalid pointer origin. */
int JLI_Launch(int argc,char** argv,int jargc,const char** jargv,int appc,const char** appv,const char* full,const char* dot,const char* pname,const char* lname,unsigned char javaargs,unsigned char wildcard,unsigned char javaw,int ergo){
 (void)jargc;(void)jargv;(void)appc;(void)appv;(void)full;(void)dot;(void)pname;(void)lname;(void)javaargs;(void)wildcard;(void)javaw;(void)ergo;
 assert(argc==63&&argv[argc]==NULL);for(int i=0;i<argc;i++)assert(argv[i]&&strlen(argv[i])>0);abort();
}
