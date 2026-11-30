package org.ruoyi.nail.handprofile;

import org.ruoyi.nail.catalog.media.StyleImageValidator;
import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.*;

/** Decode after bounded image validation; re-encoding without metadata strips EXIF and appended payloads. */
public class HandPhotoImage {
    public static final int MAX_BYTES=10*1024*1024;
    private final StyleImageValidator images;
    public HandPhotoImage(StyleImageValidator images){this.images=images;}
    public record Sanitized(byte[] bytes,String digest,int width,int height,String hint) { }
    public Sanitized sanitize(byte[] input,String mime) {
        var checked=images.validate(input,mime);
        try {
            var decoded=ImageIO.read(new ByteArrayInputStream(checked.originalBytes()));
            var clean=new BufferedImage(decoded.getWidth(),decoded.getHeight(),BufferedImage.TYPE_INT_RGB);
            var graphics=clean.createGraphics();
            try { graphics.setColor(Color.WHITE); graphics.fillRect(0,0,clean.getWidth(),clean.getHeight()); graphics.drawImage(decoded,0,0,null); }
            finally {graphics.dispose();}
            double total=0; long pixels=0;
            for(int y=0;y<clean.getHeight();y+=16) for(int x=0;x<clean.getWidth();x+=16){int rgb=clean.getRGB(x,y);total+=(((rgb>>16)&255)+((rgb>>8)&255)+(rgb&255))/3.0;pixels++;}
            String hint=total/pixels<40?"LOW_LIGHT":total/pixels>230?"HIGH_LIGHT":"CHECK_ALL_FIVE_FINGERS";
            var output=new ByteArrayOutputStream();
            if(!ImageIO.write(clean,"jpeg",output)) HandProfileSupport.invalid();
            byte[] bytes=output.toByteArray(); if(bytes.length>MAX_BYTES) HandProfileSupport.invalid();
            return new Sanitized(bytes,HandProfileSupport.digest(bytes),clean.getWidth(),clean.getHeight(),hint);
        } catch(IOException e){HandProfileSupport.invalid(); return null;}
    }
}
