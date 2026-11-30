package local.wetype.gridfont.v60201;
import static org.junit.Assert.*;
import java.io.File;
import java.io.FileOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Exercise the production early guard, not the entry test's injectable ArchiveCheck. */
public class Archive60201Test {
    @Rule public final TemporaryFolder files=new TemporaryFolder();
    @Test public void corruptOrDifferentDistributionRejected() throws Exception {
        assertFalse(Build60201.archive(null));assertFalse(Build60201.archive(""));
        File invalid=files.newFile("broken.apk");assertFalse(Build60201.archive(invalid.getPath()));
        for(int length:new int[]{0,65571,65572}){
            File other=files.newFile("other"+length+".apk");
            try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(other))){z.putNextEntry(new ZipEntry("AndroidManifest.xml"));z.write(new byte[length]);z.closeEntry();}
            assertFalse("same length is not the same manifest",Build60201.archive(other.getPath()));
        }
    }
}
