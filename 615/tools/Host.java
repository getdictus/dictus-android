package dev.pivisolutions.dictus.touchhost;
import android.app.Activity; import android.os.Bundle; import android.text.*; import android.view.*; import android.view.inputmethod.*; import android.widget.*;
import java.io.*; import java.net.*; import java.util.*; import java.util.concurrent.*;
/** One text field (a second one on demand) and a local socket. Every time is in ms of the monotonic clock, the clock of touch events.
 * C clears by setText(""), E by getText().clear(): both answer the time of the change. G gives every change since, as time=text. K shows the keyboard.
 * X hides the keyboard, then clears. W waits for the keyboard to be visible, and says since when. R: two fields, text in the first, focus there. F: when the
 * second took the focus. A: the field asks for capitals only (CAP_CHARACTERS). N: back to sentences. 1: back to one field. T: the last touch in the app. */
public class Host extends Activity {
  static EditText f, g; static final List<String> log = new ArrayList<>(); static volatile String touch = "none"; static boolean served; static Host me;
  static volatile double visible = 0, focused = 0;
  static double ms(){ return System.nanoTime()/1e6; }
  static String at(double t){ return String.format(Locale.ROOT, "%.2f", t); }
  EditText field(){ EditText f=new EditText(this);
    f.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES|InputType.TYPE_TEXT_FLAG_AUTO_CORRECT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    f.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI|EditorInfo.IME_FLAG_NO_FULLSCREEN); f.setGravity(Gravity.TOP); f.setPadding(30,200,30,0); f.setTextSize(18);
    f.addTextChangedListener(new TextWatcher(){ public void beforeTextChanged(CharSequence s,int a,int c,int d){} public void onTextChanged(CharSequence s,int a,int c,int d){}
      public void afterTextChanged(Editable e){ synchronized(log){ log.add(at(ms())+"="+e); } } });
    return f; }
  @Override public void onCreate(Bundle b){ super.onCreate(b); me=this; f=field(); g=field(); g.setVisibility(View.GONE);
    LinearLayout l=new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL);
    l.addView(f,new LinearLayout.LayoutParams(-1,0,1)); l.addView(g,new LinearLayout.LayoutParams(-1,0,1));
    g.setOnFocusChangeListener((v,has)->{ if(has) focused=ms(); });
    l.setOnApplyWindowInsetsListener((v,i)->{ boolean on=i.isVisible(WindowInsets.Type.ime()); if(!on) visible=0; else if(visible==0) visible=ms(); return v.onApplyWindowInsets(i); });
    setContentView(l); f.requestFocus(); if(!served){ served=true; new Thread(this::serve).start(); } }
  @Override public boolean dispatchTouchEvent(MotionEvent e){ StringBuilder s=new StringBuilder(); for(int i=0;i<e.getPointerCount();i++) s.append(e.getRawX(i)).append(',').append(e.getRawY(i)).append(',').append(e.getTouchMajor(i)).append(' '); if(e.getActionMasked()!=MotionEvent.ACTION_UP) touch=s.toString(); return super.dispatchTouchEvent(e); }
  static void ui(Runnable r) throws Exception { CountDownLatch l=new CountDownLatch(1); f.post(()->{ r.run(); l.countDown(); }); l.await(); }
  static void forget(){ synchronized(log){ log.clear(); } }
  static InputMethodManager imm(){ return me.getSystemService(InputMethodManager.class); }
  void serve(){ try(ServerSocket ss=new ServerSocket(5760,4,InetAddress.getByName("127.0.0.1"))){ while(true) try(Socket s=ss.accept()){ BufferedReader r=new BufferedReader(new InputStreamReader(s.getInputStream())); OutputStream o=s.getOutputStream(); String c;
    while((c=r.readLine())!=null){ String a="ok"; final double[] t={0}; switch(c){
      case "C": ui(()->{ t[0]=ms(); if(f.length()>0) f.setText(""); forget(); }); a=at(t[0]); break;
      case "E": ui(()->{ t[0]=ms(); f.getText().clear(); forget(); }); a=at(t[0]); break;
      case "K": ui(()->{ f.requestFocus(); imm().restartInput(f); imm().showSoftInput(f,0); }); break;
      case "X": ui(()->{ imm().hideSoftInputFromWindow(f.getWindowToken(),0); f.postDelayed(()->{ f.setText(""); forget(); },400); }); break;
      case "W": { double end=ms()+3000; while(visible==0 && ms()<end) Thread.sleep(0,200000); a=at(visible); break; }
      case "R": ui(()->{ g.setVisibility(View.VISIBLE); f.setText("Bonjour"); f.setSelection(7); g.setText(""); f.requestFocus(); focused=0; forget(); }); break;
      case "F": { double end=ms()+3000; while(focused==0 && ms()<end) Thread.sleep(0,200000); a=at(focused); break; }
      case "1": ui(()->{ g.setVisibility(View.GONE); f.setText(""); f.requestFocus(); forget(); }); break;
      case "A": ui(()->f.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS|InputType.TYPE_TEXT_FLAG_MULTI_LINE)); break;
      case "N": ui(()->f.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES|InputType.TYPE_TEXT_FLAG_AUTO_CORRECT|InputType.TYPE_TEXT_FLAG_MULTI_LINE)); break;
      case "T": a=touch; break;
      case "G": ui(()->{}); synchronized(log){ a=String.join("\u241F",log).replace("\n","\u23CE").replace("\t"," "); if(a.isEmpty()) a="-"; } break; }
      o.write((a+"\n").getBytes("UTF-8")); o.flush(); } } catch(Exception e){} } catch(Exception e){ throw new RuntimeException(e); } }
}
