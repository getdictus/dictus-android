// Plays multi-touch gestures on a kernel input device (protocol B) and reads back what the host
// app's field received. stdin, one gesture per line:
//   id|wait_ms|flags|t,slot,D/M/U,rawx,rawy,major;...   flags: c clears the field first, p<path>@<ms> screencap
// Events of the same t go in one SYN frame. stdout: id <tab> worst lateness (us) <tab> host answer.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <fcntl.h>
#include <time.h>
#include <sys/wait.h>
#include <sys/socket.h>
#include <netinet/in.h>
#include <arpa/inet.h>
#include <linux/input.h>
static int dev, sk; static FILE *in; static int track = 100;
static void add(struct input_event *b, int *n, int t, int c, int v){ memset(&b[*n],0,sizeof *b); b[*n].type=t; b[*n].code=c; b[*n].value=v; (*n)++; }
static long long now(){ struct timespec t; clock_gettime(CLOCK_MONOTONIC,&t); return t.tv_sec*1000000LL+t.tv_nsec/1000; }
static void until(long long us){ struct timespec t={us/1000000,(us%1000000)*1000}; while(clock_nanosleep(CLOCK_MONOTONIC,TIMER_ABSTIME,&t,0)); }
static void ask(const char *c, char *out, int len){ dprintf(sk,"%s\n",c); if(!fgets(out,len,in)){ fprintf(stderr,"host gone\n"); exit(3);} out[strcspn(out,"\n")]=0; }
int main(int argc,char**argv){
  dev=open(argv[1],O_WRONLY); if(dev<0){perror("dev");return 2;}
  sk=socket(AF_INET,SOCK_STREAM,0); struct sockaddr_in a={.sin_family=AF_INET,.sin_port=htons(5760)}; a.sin_addr.s_addr=htonl(INADDR_LOOPBACK);
  if(connect(sk,(void*)&a,sizeof a)){perror("host");return 2;} in=fdopen(sk,"r");
  static char line[1<<17], ans[1<<16]; int down=0;
  while(fgets(line,sizeof line,stdin)){
    line[strcspn(line,"\n")]=0; if(!*line) continue;
    char *rest=line, *id=strsep(&rest,"|");
    char *w=strsep(&rest,"|"), *fl=strsep(&rest,"|"); int wait_ms=atoi(w);
    if(!strcmp(id,"!")){ if(*fl=='X'){ system(fl+2); strcpy(ans,"done"); } else ask(fl,ans,sizeof ans); if(wait_ms) usleep(wait_ms*1000); printf("!%s\t0\t%s\n",fl,ans); fflush(stdout); continue; }
    if(strchr(fl,'c')==fl){ ask("C",ans,sizeof ans); usleep(45000); fl++; }
    pid_t child=0; if(*fl=='p'){ char path[200]; int ms; sscanf(fl+1,"%199[^@]@%d",path,&ms); child=fork(); if(!child){ usleep(ms*1000); execlp("screencap","screencap","-p",path,(char*)0); _exit(1);} }
    long long t0=now()+3000, worst=0; char *ev=strsep(&rest,";");
    while(ev){
      struct input_event b[64]; int n=0, t; int cur; sscanf(ev,"%d",&cur); t=cur;
      while(ev && t==cur){ int s,x=0,y=0,mj=8; char act; sscanf(ev,"%d,%d,%c,%d,%d,%d",&t,&s,&act,&x,&y,&mj);
        add(b,&n,EV_ABS,ABS_MT_SLOT,s);
        if(act=='D'){ add(b,&n,EV_ABS,ABS_MT_TRACKING_ID,track++); if(!down++) add(b,&n,EV_KEY,BTN_TOUCH,1); }
        if(act=='U'){ add(b,&n,EV_ABS,ABS_MT_TRACKING_ID,-1); if(!--down) add(b,&n,EV_KEY,BTN_TOUCH,0); }
        else { add(b,&n,EV_ABS,ABS_MT_POSITION_X,x); add(b,&n,EV_ABS,ABS_MT_POSITION_Y,y); add(b,&n,EV_ABS,ABS_MT_TOUCH_MAJOR,mj); add(b,&n,EV_ABS,ABS_MT_PRESSURE,512); }
        ev=strsep(&rest,";"); if(ev) sscanf(ev,"%d",&t); }
      add(b,&n,EV_SYN,SYN_REPORT,0);
      until(t0+cur*1000LL); long long late=now()-t0-cur*1000LL; if(late>worst) worst=late;
      if(write(dev,b,n*sizeof *b)!=(ssize_t)(n*sizeof *b)){perror("write");return 4;}
    }
    usleep(wait_ms*1000); if(child) waitpid(child,0,0);
    ask("G",ans,sizeof ans); printf("%s\t%lld\t%s\n",id,worst,ans); fflush(stdout);
  }
  return 0;
}
