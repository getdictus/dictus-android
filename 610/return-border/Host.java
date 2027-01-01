package dev.pivisolutions.dictus.touchhost;
import android.app.Activity; import android.os.Bundle; import android.text.*; import android.view.*; import android.view.inputmethod.*; import android.widget.EditText;
import java.io.*; import java.net.*; import java.util.*; import java.util.concurrent.*;
/** One text field, and a local socket: C clears it, G gives every change since, T the last touch, K shows the keyboard. */
public class Host extends Activity {
  static EditText f; static final List<String> log = new ArrayList<>(); static volatile String touch = "none"; static final java.util.concurrent.atomic.AtomicInteger reads=new java.util.concurrent.atomic.AtomicInteger(); static boolean served; static Host me;
  @Override public void onCreate(Bundle b){ super.onCreate(b); me=this; f=new EditText(this){ @Override public InputConnection onCreateInputConnection(EditorInfo i){ InputConnection c=super.onCreateInputConnection(i); return c==null?null:new InputConnectionWrapper(c,false){ @Override public CharSequence getTextBeforeCursor(int n,int g){ reads.incrementAndGet(); return super.getTextBeforeCursor(n,g); } }; } };
    f.setOnEditorActionListener((v,a,e)->{ if(a==EditorInfo.IME_ACTION_GO){ synchronized(log){ log.add("[GO]"); } return true; } return false; });
    f.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES|InputType.TYPE_TEXT_FLAG_AUTO_CORRECT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    f.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI|EditorInfo.IME_FLAG_NO_FULLSCREEN); f.setGravity(Gravity.TOP); f.setPadding(30,200,30,0); f.setTextSize(18);
    f.addTextChangedListener(new TextWatcher(){ public void beforeTextChanged(CharSequence s,int a,int c,int d){} public void onTextChanged(CharSequence s,int a,int c,int d){}
      public void afterTextChanged(Editable e){ synchronized(log){ log.add(e.toString()); } } });
    setContentView(f); f.requestFocus(); if(!served){ served=true; new Thread(this::serve).start(); } }
  @Override public boolean dispatchTouchEvent(MotionEvent e){ StringBuilder s=new StringBuilder(); for(int i=0;i<e.getPointerCount();i++) s.append(e.getRawX(i)).append(',').append(e.getRawY(i)).append(',').append(e.getTouchMajor(i)).append(' '); if(e.getActionMasked()!=MotionEvent.ACTION_UP) touch=s.toString(); return super.dispatchTouchEvent(e); }
  static void ui(Runnable r) throws Exception { CountDownLatch l=new CountDownLatch(1); f.post(()->{ r.run(); l.countDown(); }); l.await(); }
  void serve(){ try(ServerSocket ss=new ServerSocket(5760,4,InetAddress.getByName("127.0.0.1"))){ while(true) try(Socket s=ss.accept()){ BufferedReader r=new BufferedReader(new InputStreamReader(s.getInputStream())); OutputStream o=s.getOutputStream(); String c;
    while((c=r.readLine())!=null){ String a="ok"; if(c.startsWith("F ")){ String[] p=c.split(" "); ui(()->{ int t=InputType.TYPE_CLASS_TEXT, op=EditorInfo.IME_FLAG_NO_EXTRACT_UI|EditorInfo.IME_FLAG_NO_FULLSCREEN;
        // F <text|uri|password> <content> <selection start>: a new kind of field, its text, and what is selected up to the end
        if(p[1].equals("text")) t|=InputType.TYPE_TEXT_FLAG_MULTI_LINE; else { t|=p[1].equals("uri")?InputType.TYPE_TEXT_VARIATION_URI:InputType.TYPE_TEXT_VARIATION_PASSWORD; op|=EditorInfo.IME_ACTION_GO; }
        f.setInputType(t); f.setImeOptions(op); f.setText(p[2]); f.setSelection(Integer.parseInt(p[3]),p[2].length()); me.getSystemService(InputMethodManager.class).restartInput(f); }); }
      else switch(c){
      case "C": ui(()->{ if(f.length()>0) f.setText(""); synchronized(log){ log.clear(); } }); break;
      case "K": ui(()->{ InputMethodManager m=me.getSystemService(InputMethodManager.class); f.requestFocus(); m.restartInput(f); m.showSoftInput(f,0); }); break;
      case "Z": ui(()->{}); synchronized(log){ log.clear(); } reads.set(0); break;
      case "R": ui(()->{}); synchronized(log){ a="text="+f.getText().toString().replace("\n","\u23CE")+" action="+log.contains("[GO]")+" reads="+reads.get(); } break;
      case "T": a=touch; break;
      case "H": ui(()->me.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(f.getWindowToken(),0)); break;
      case "G": ui(()->{}); synchronized(log){ a=String.join("\u241F",log).replace("\n","\u23CE").replace("\t"," "); if(a.isEmpty()) a="-"; } break; }
      o.write((a+"\n").getBytes("UTF-8")); o.flush(); } } catch(Exception e){} } catch(Exception e){ throw new RuntimeException(e); } }
}
