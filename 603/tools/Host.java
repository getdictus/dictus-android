package dev.pivisolutions.dictus.touchhost;
import android.app.Activity; import android.os.Bundle; import android.text.*; import android.view.*; import android.view.inputmethod.*; import android.widget.EditText;
import java.io.*; import java.net.*; import java.util.*; import java.util.concurrent.*;
/** One text field, and a local socket: C clears it, G gives every change since, T the last touch, K shows the keyboard. */
public class Host extends Activity {
  static EditText f; static final List<String> log = new ArrayList<>(); static volatile String touch = "none"; static boolean served; static Host me;
  @Override public void onCreate(Bundle b){ super.onCreate(b); me=this; f=new EditText(this);
    f.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES|InputType.TYPE_TEXT_FLAG_AUTO_CORRECT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    f.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI|EditorInfo.IME_FLAG_NO_FULLSCREEN); f.setGravity(Gravity.TOP); f.setPadding(30,200,30,0); f.setTextSize(18);
    f.addTextChangedListener(new TextWatcher(){ public void beforeTextChanged(CharSequence s,int a,int c,int d){} public void onTextChanged(CharSequence s,int a,int c,int d){}
      public void afterTextChanged(Editable e){ synchronized(log){ log.add(e.toString()); } } });
    setContentView(f); f.requestFocus(); if(!served){ served=true; new Thread(this::serve).start(); } }
  @Override public boolean dispatchTouchEvent(MotionEvent e){ StringBuilder s=new StringBuilder(); for(int i=0;i<e.getPointerCount();i++) s.append(e.getRawX(i)).append(',').append(e.getRawY(i)).append(',').append(e.getTouchMajor(i)).append(' '); if(e.getActionMasked()!=MotionEvent.ACTION_UP) touch=s.toString(); return super.dispatchTouchEvent(e); }
  static void ui(Runnable r) throws Exception { CountDownLatch l=new CountDownLatch(1); f.post(()->{ r.run(); l.countDown(); }); l.await(); }
  void serve(){ try(ServerSocket ss=new ServerSocket(5760,4,InetAddress.getByName("127.0.0.1"))){ while(true) try(Socket s=ss.accept()){ BufferedReader r=new BufferedReader(new InputStreamReader(s.getInputStream())); OutputStream o=s.getOutputStream(); String c;
    while((c=r.readLine())!=null){ String a="ok"; switch(c){
      case "C": ui(()->{ if(f.length()>0) f.setText(""); synchronized(log){ log.clear(); } }); break;
      case "K": ui(()->{ InputMethodManager m=me.getSystemService(InputMethodManager.class); f.requestFocus(); m.restartInput(f); m.showSoftInput(f,0); }); break;
      case "T": a=touch; break;
      case "H": ui(()->me.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(f.getWindowToken(),0)); break;
      case "G": ui(()->{}); synchronized(log){ a=String.join("\u241F",log).replace("\n","\u23CE").replace("\t"," "); if(a.isEmpty()) a="-"; } break; }
      o.write((a+"\n").getBytes("UTF-8")); o.flush(); } } catch(Exception e){} } catch(Exception e){ throw new RuntimeException(e); } }
}
