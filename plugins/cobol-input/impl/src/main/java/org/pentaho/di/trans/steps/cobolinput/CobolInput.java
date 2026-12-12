package org.pentaho.di.trans.steps.cobolinput;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;

import org.apache.commons.vfs2.FileObject;
import org.pentaho.di.core.exception.KettleException;
import org.pentaho.di.core.row.RowMeta;
import org.pentaho.di.core.vfs.KettleVFS;
import org.pentaho.di.trans.Trans;
import org.pentaho.di.trans.TransMeta;
import org.pentaho.di.trans.step.BaseStep;
import org.pentaho.di.trans.step.StepDataInterface;
import org.pentaho.di.trans.step.StepInterface;
import org.pentaho.di.trans.step.StepMeta;
import org.pentaho.di.trans.step.StepMetaInterface;

public class CobolInput extends BaseStep implements StepInterface {
  private CobolInputMeta meta;
  private CobolInputData data;

  public CobolInput( StepMeta stepMeta, StepDataInterface stepDataInterface, int copyNr, TransMeta transMeta,
    Trans trans ) {
    super( stepMeta, stepDataInterface, copyNr, transMeta, trans );
  }

  @Override
  public boolean init( StepMetaInterface stepMetaInterface, StepDataInterface stepDataInterface ) {
    meta = (CobolInputMeta) stepMetaInterface;
    data = (CobolInputData) stepDataInterface;
    if ( !super.init( stepMetaInterface, stepDataInterface ) ) {
      return false;
    }

    try {
      data.layout = meta.loadLayout( getTransMeta().getBowl(), this );
      data.charset = Charset.forName( environmentSubstitute( meta.getEncoding() ) );
      String filename = environmentSubstitute( meta.getFilename() );
      FileObject file = KettleVFS.getInstance( getTransMeta().getBowl() ).getFileObject( filename, getTransMeta() );
      data.inputStream = file.getContent().getInputStream();
      data.outputRowMeta = new RowMeta();
      meta.getFields( getTransMeta().getBowl(), data.outputRowMeta, getStepname(), null, null, this, repository,
        metaStore );
      return true;
    } catch ( Exception e ) {
      logError( "Unable to initialize COBOL input", e );
      setErrors( 1 );
      return false;
    }
  }

  @Override
  public boolean processRow( StepMetaInterface stepMetaInterface, StepDataInterface stepDataInterface )
    throws KettleException {
    try {
      byte[] record = readRecord( data.inputStream, data.layout.getRecordLength() );
      if ( record == null ) {
        setOutputDone();
        return false;
      }
      putRow( data.outputRowMeta, new CobolRecordDecoder().decode( record, data.layout, data.charset ) );
      incrementLinesInput();
      return true;
    } catch ( IOException | IllegalArgumentException e ) {
      throw new KettleException( "Unable to decode COBOL record " + ( getLinesInput() + 1 ), e );
    }
  }

  private byte[] readRecord( InputStream input, int recordLength ) throws IOException {
    byte[] record = new byte[recordLength];
    int offset = 0;
    while ( offset < record.length ) {
      int count = input.read( record, offset, record.length - offset );
      if ( count < 0 ) {
        if ( offset == 0 ) {
          return null;
        }
        throw new EOFException( "Incomplete fixed-length record: expected " + recordLength + " bytes, got " + offset );
      }
      if ( count == 0 ) {
        int nextByte = input.read();
        if ( nextByte < 0 ) {
          if ( offset == 0 ) {
            return null;
          }
          throw new EOFException( "Incomplete fixed-length record: expected " + recordLength + " bytes, got " + offset );
        }
        record[offset++] = (byte) nextByte;
      } else {
        offset += count;
      }
    }
    return record;
  }

  @Override
  public void dispose( StepMetaInterface stepMetaInterface, StepDataInterface stepDataInterface ) {
    if ( data != null && data.inputStream != null ) {
      try {
        data.inputStream.close();
      } catch ( IOException e ) {
        logError( "Unable to close COBOL input file", e );
      }
    }
    super.dispose( stepMetaInterface, stepDataInterface );
  }
}