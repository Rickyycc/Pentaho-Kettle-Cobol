package org.pentaho.di.trans.steps.cobolinput;

import java.io.InputStream;
import java.nio.charset.Charset;

import org.pentaho.di.core.row.RowMetaInterface;
import org.pentaho.di.trans.step.BaseStepData;
import org.pentaho.di.trans.step.StepDataInterface;

public class CobolInputData extends BaseStepData implements StepDataInterface {
  InputStream inputStream;
  Charset charset;
  CobolCopybookParser.Layout layout;
  RowMetaInterface outputRowMeta;
}