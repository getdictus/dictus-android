// Plays multi-touch gestures on a kernel input device (protocol B) and reads back what the host
// app's field received. stdin, one gesture per line:
//   id|wait_ms|flag|t,slot,D/M/U,rawx,rawy,major;...   The flag says what happens before the first finger-down, D ms after it at the earliest:
//   -  nothing      c<D>  the host clears by setText("")      e<D>  the host clears by Editable.clear()
//   s<D>:x0,y0,x1,y1,mean   clears by setText(""), then waits until this rectangle of the screen has this mean colour (shift shown active)
//   o<D>:rawx,rawy   taps the field, waits for the keyboard to be visible      f<D>:rawx,rawy   taps the second field; D counts from that tap's lift
// Events of the same t go in one SYN frame. stdout: id, worst lateness (us), time of the change (ms), lift of the field tap (ms), first finger-down (ms), host answer.
// Without a host (argv 2 = nohost) only the flag - works. Times: monotonic clock.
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
static int dev, sk; static FILE *in; static int track = 100; static int nohost;
static void add(struct input_event *b, int *n, int t, int c, int v){ memset(&b[*n],0,sizeof *b); b[*n].type=t; b[*n].code=c; b[*n].value=v; (*n)++; }
static long long now(){ struct timespec t; clock_gettime(CLOCK_MONOTONIC,&t); return t.tv_sec*1000000LL+t.tv_nsec/1000; }
static void until(long long us){ struct timespec t={us/1000000,(us%1000000)*1000}; while(clock_nanosleep(CLOCK_MONOTONIC,TIMER_ABSTIME,&t,0)); }
static void ask(const char *c, char *out, int len){ if(nohost){ strcpy(out,"-"); return; } dprintf(sk,"%s\n",c); if(!fgets(out,len,in)){ fprintf(stderr,"host gone\n"); exit(3);} out[strcspn(out,"\n")]=0; }
static double ms(){ struct timespec t; clock_gettime(CLOCK_MONOTONIC,&t); return t.tv_sec*1e3+t.tv_nsec/1e6; }
/* Mean of R, G and B over a rectangle of the screen, from the raw screencap. */
static double mean(int x0,int y0,int x1,int y1){
  static unsigned char buf[3200*1600*4+16]; FILE *p=popen("screencap","r"); size_t n=fread(buf,1,sizeof buf,p); pclose(p); if(n<16) return -1;
  int w=*(int*)buf; double s=0; long c=0; for(int y=y0;y<y1;y++) for(int x=x0;x<x1;x++){ size_t i=16+4*((size_t)y*w+x); if(i+3>=n) return -1; s+=buf[i]+buf[i+1]+buf[i+2]; c+=3; } return s/c; }
static void finger(int down,int x,int y){ struct input_event b[16]; int n=0; add(b,&n,EV_ABS,ABS_MT_SLOT,0);
  if(down){ add(b,&n,EV_ABS,ABS_MT_TRACKING_ID,track++); add(b,&n,EV_KEY,BTN_TOUCH,1); add(b,&n,EV_ABS,ABS_MT_POSITION_X,x); add(b,&n,EV_ABS,ABS_MT_POSITION_Y,y); add(b,&n,EV_ABS,ABS_MT_TOUCH_MAJOR,8); add(b,&n,EV_ABS,ABS_MT_PRESSURE,512); }
  else { add(b,&n,EV_ABS,ABS_MT_TRACKING_ID,-1); add(b,&n,EV_KEY,BTN_TOUCH,0); }
  add(b,&n,EV_SYN,SYN_REPORT,0); if(write(dev,b,n*sizeof *b)<0) perror("write"); }
int main(int argc,char**argv){ nohost=argc>2;
  dev=open(argv[1],O_WRONLY); if(dev<0){perror("dev");return 2;}
  sk=socket(AF_INET,SOCK_STREAM,0); struct sockaddr_in a={.sin_family=AF_INET,.sin_port=htons(5760)}; a.sin_addr.s_addr=htonl(INADDR_LOOPBACK);
  if(!nohost) if(connect(sk,(void*)&a,sizeof a)){perror("host");return 2;} if(!nohost) in=fdopen(sk,"r");
  static char line[1<<17], ans[1<<16]; int down=0;
  while(fgets(line,sizeof line,stdin)){
    line[strcspn(line,"\n")]=0; if(!*line) continue;
    char *rest=line, *id=strsep(&rest,"|");
    char *w=strsep(&rest,"|"), *fl=strsep(&rest,"|"); int wait_ms=atoi(w);
    if(!strcmp(id,"!")){ if(*fl=='M'){ int a,b,c,d; sscanf(fl+1,"%d,%d,%d,%d",&a,&b,&c,&d); sprintf(ans,"%.3f",mean(a,b,c,d)); } else ask(fl,ans,sizeof ans); if(wait_ms) usleep(wait_ms*1000); printf("!%s\t0\t%s\n",fl,ans); fflush(stdout); continue; }
    double ref=0, lift=0, from=0; int d=0; char kind=*fl; char *arg=strchr(fl,':'); if(kind!='-') d=atoi(fl+1);
    if(kind=='c'||kind=='s'){ ask("C",ans,sizeof ans); from=ref=atof(ans); }
    if(kind=='e'){ ask("E",ans,sizeof ans); from=ref=atof(ans); }
    if(kind=='s'){ int a,b,c,e; double want; sscanf(arg+1,"%d,%d,%d,%d,%lf",&a,&b,&c,&e,&want); int k=0; while(k++<40){ double m=mean(a,b,c,e); if(m-want<.5&&want-m<.5) break; } from=ms(); }
    if(kind=='o'||kind=='f'){ int x,y; sscanf(arg+1,"%d,%d",&x,&y); finger(1,x,y); usleep(45000); finger(0,0,0); lift=ms();
      if(kind=='o'){ ask("W",ans,sizeof ans); from=ref=atof(ans); } else from=lift; }
    long long t0=now()+300, worst=0; if(kind!='-'){ long long t=(long long)((from+d)*1000); if(t>t0) t0=t; } double first=0; char *ev=strsep(&rest,";"); if(ev && !*ev) ev=0;
    while(ev){
      struct input_event b[64]; int n=0, t; int cur; sscanf(ev,"%d",&cur); t=cur;
      while(ev && t==cur){ int s,x=0,y=0,mj=8; char act; sscanf(ev,"%d,%d,%c,%d,%d,%d",&t,&s,&act,&x,&y,&mj);
        add(b,&n,EV_ABS,ABS_MT_SLOT,s);
        if(act=='D'){ add(b,&n,EV_ABS,ABS_MT_TRACKING_ID,track++); if(!down++) add(b,&n,EV_KEY,BTN_TOUCH,1); }
        if(act=='U'){ add(b,&n,EV_ABS,ABS_MT_TRACKING_ID,-1); if(!--down) add(b,&n,EV_KEY,BTN_TOUCH,0); }
        else { add(b,&n,EV_ABS,ABS_MT_POSITION_X,x); add(b,&n,EV_ABS,ABS_MT_POSITION_Y,y); add(b,&n,EV_ABS,ABS_MT_TOUCH_MAJOR,mj); add(b,&n,EV_ABS,ABS_MT_PRESSURE,512); }
        ev=strsep(&rest,";"); if(ev) sscanf(ev,"%d",&t); }
      add(b,&n,EV_SYN,SYN_REPORT,0);
      until(t0+cur*1000LL); long long late=now()-t0-cur*1000LL; if(late>worst) worst=late; if(first==0) first=ms();
      if(write(dev,b,n*sizeof *b)!=(ssize_t)(n*sizeof *b)){perror("write");return 4;}
    }
    if(kind=='f'){ ask("F",ans,sizeof ans); ref=atof(ans); } usleep(wait_ms*1000);
    ask("G",ans,sizeof ans); printf("%s\t%lld\t%.2f\t%.2f\t%.2f\t%s\n",id,worst,ref,lift,first,ans); fflush(stdout);
  }
  return 0;
}
