import native from 'libentry.so';

@Entry
@Component
struct Index {
  @State status: string = 'loading engine...';

  aboutToAppear() {
    try {
      // calls civileg_ping() exported from libkn.so (Kotlin @CName) via NAPI glue
      this.status = 'Engine OK, ping=' + native.ping();
    } catch (e) {
      this.status = 'Engine load failed: ' + JSON.stringify(e);
    }
  }

  build() {
    Column() {
      Text('Civil EG').fontSize(28).fontWeight(FontWeight.Bold)
      Text(this.status).fontSize(16).margin({ top: 16 })
    }.width('100%').height('100%').justifyContent(FlexAlign.Center)
  }
}
