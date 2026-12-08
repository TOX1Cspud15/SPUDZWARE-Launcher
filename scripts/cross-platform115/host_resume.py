from pathlib import Path
exec(Path(__file__).with_name('edit.py').read_text().split("edit('native/shared")[0])
p='native/android/src/main/java/net/spudzware/launcher/mobile/hosting/HostHttp.java'
s=(R/p).read_text();start=s.index('    public void download(');end=s.index('    public static String checksum',start)
edit(p,s[start:end],'''    public void download(String url,File target,String algorithm,String expected,long max,Progress progress) throws Exception {
        trustedDownload(url);if(max<=0||!expected.matches(algorithm.equals("SHA-1")?"[a-f0-9]{40}":algorithm.equals("SHA-256")?"[a-f0-9]{64}":"a^"))throw new IOException("Download checksum is missing.");
        if(target.isFile()&&checksum(target,algorithm).equals(expected))return;
        File partial=new File(target.getPath()+".partial"),receipt=new File(target.getPath()+".resume.json");
        if(!target.getParentFile().isDirectory()&&!target.getParentFile().mkdirs())throw new IOException("Download storage unavailable.");
        JSONObject saved=null;try{saved=net.spudzware.nativecore.runtime.RuntimeFiles.object(receipt);}catch(Exception ignored){}
        if(saved==null||!url.equals(saved.optString("url"))||!expected.equals(saved.optString("checksum"))||partial.length()>max){java.nio.file.Files.deleteIfExists(partial.toPath());saved=new JSONObject().put("url",url).put("checksum",expected);net.spudzware.nativecore.runtime.RuntimeFiles.write(receipt,saved);}
        String current=url;long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(5);int retry=0;
        for(int redirects=0;redirects<9;redirects++){
            if(cancelled||Thread.currentThread().isInterrupted()||System.nanoTime()>deadline)throw new InterruptedIOException("Download paused. Downloaded bytes are kept for Resume.");trustedDownload(current);
            long offset=partial.length();Request.Builder request=new Request.Builder().url(current).header("User-Agent",USER_AGENT).header("Accept-Encoding","identity");
            if(offset>0){request.header("Range","bytes="+offset+"-");if(!saved.optString("etag").isEmpty())request.header("If-Range",saved.optString("etag"));}
            Call call=client.newBuilder().callTimeout(Math.max(1,deadline-System.nanoTime()),TimeUnit.NANOSECONDS).build().newCall(request.build());active=call;
            try(Response response=call.execute()){
                if(response.isRedirect()){String next=response.header("Location");if(next==null)throw new IOException("Invalid download redirect.");current=URI.create(current).resolve(next).toString();continue;}
                if(response.code()==416&&offset>0){if(checksum(partial,algorithm).equals(expected)){net.spudzware.nativecore.runtime.RuntimeFiles.move(partial,target);receipt.delete();return;}partial.delete();saved.remove("etag");continue;}
                if(!response.isSuccessful()||response.body()==null)throw new IOException("Download failed (HTTP "+response.code()+"). Resume is available.");
                boolean append=response.code()==206;long total=response.body().contentLength();
                if(append){java.util.regex.Matcher m=java.util.regex.Pattern.compile("bytes ([0-9]+)-([0-9]+)/([0-9]+)").matcher(response.header("Content-Range",""));if(!m.matches()||Long.parseLong(m.group(1))!=offset||Long.parseLong(m.group(2))<offset)throw new IOException("Invalid download resume range.");total=Long.parseLong(m.group(3));String tag=response.header("ETag","");if(!saved.optString("etag").isEmpty()&&!tag.isEmpty()&&!tag.equals(saved.optString("etag"))){partial.delete();saved.remove("etag");continue;}}
                else{if(response.code()!=200)throw new IOException("Unexpected download response.");offset=0;}
                if(total>max)throw new IOException("Download exceeds storage limit.");String etag=response.header("ETag","");if(!etag.isEmpty()&&!etag.startsWith("W/"))saved.put("etag",etag);net.spudzware.nativecore.runtime.RuntimeFiles.write(receipt,saved);
                long bytes=offset;try(InputStream in=response.body().byteStream();OutputStream out=new BufferedOutputStream(net.spudzware.nativecore.runtime.StorageGuard.output(partial,append))){byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1){if(cancelled||Thread.currentThread().isInterrupted()||System.nanoTime()>deadline)throw new InterruptedIOException("Download paused. Downloaded bytes are kept for Resume.");bytes+=n;if(bytes>max){partial.delete();receipt.delete();throw new IOException("Download exceeds size limit.");}out.write(buf,0,n);net.spudzware.nativecore.NativeOperations.wire(n);progress.update(bytes,total);}}
                if(total>=0&&bytes!=total)throw new java.io.EOFException("Connection interrupted before download completed.");
                if(!checksum(partial,algorithm).equals(expected)){partial.delete();receipt.delete();throw new IOException("Download checksum did not match; file rejected.");}
                net.spudzware.nativecore.runtime.RuntimeFiles.move(partial,target);receipt.delete();return;
            }catch(java.net.SocketException|java.net.SocketTimeoutException|java.io.EOFException e){if(cancelled||Thread.currentThread().isInterrupted()||retry++>=2)throw new IOException("Connection interrupted. Resume keeps downloaded bytes.",e);Thread.sleep(300L*retry);current=url;}
            finally{if(active==call)active=null;}
        }throw new IOException("Too many download redirects or resume attempts.");
    }
''')
edit('src/components/LogViewer.tsx','<p>{f.detail}</p>','<p>{f.detail}</p>{f.evidence&&<details><summary>Matching log lines</summary><pre>{f.evidence}</pre></details>}')
print('Hosting download resume added')
