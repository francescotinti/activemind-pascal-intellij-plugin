{
  What a Pascal Server Page can name without declaring it: the objects, classes and functions the server
  registers with Pascal Script before compiling a page.

  Transcribed from the server's own registration — src/pspengine.pas, ScriptOnUses — at server commit
  c089623 (2026-12-10) and checked on the running server (pspd --dev, one page per object). This file is
  a description in Pascal syntax for the editor: it is never compiled. The server is the authority; when
  its API changes, this file follows (PspServerApiTest compares the two when PSP_SERVER_SOURCE is set).

  Not here, because they are not the server's but each site's: the objects a site adds with
  PspBeans.Add, and what before.psp declares.
}
unit PspServerApi;

interface

type
  TPspRequest = class
  public
    function QueryString(const Name: string): string;
    function Form(const Name: string): string;
    function Cookies(const Name: string): string;
    function ServerVariables(const Name: string): string;
    function QueryCount(const Name: string): Integer;
    function QueryItem(const Name: string; Index: Integer): string;
    function FormCount(const Name: string): Integer;
    function FormItem(const Name: string; Index: Integer): string;
    function FileCount: Integer;
    function FileField(Index: Integer): string;
    function FileName(Index: Integer): string;
    function FileType(Index: Integer): string;
    function FileSize(Index: Integer): Integer;
    function SafeFileName(Index: Integer): string;
    function SaveFile(Index: Integer; const Name: string): Boolean;
    function FileKind(Index: Integer): string;
    function FileImageWidth(Index: Integer): Integer;
    function FileImageHeight(Index: Integer): Integer;
    function SaveImage(Index: Integer; const Name: string; MaxWidth, MaxHeight: Integer): Boolean;
    function SaveImageCropped(Index: Integer; const Name: string; MaxWidth, MaxHeight: Integer): Boolean;
    { read-only; the default property: Request['name'] }
    property Item[const Name: string]: string; default;
  end;

  TPspResponse = class
  public
    procedure Write(const V: Variant);
    procedure Redirect(const URL: string);
    procedure RedirectPermanent(const URL: string);
    procedure AddHeader(const Name, Value: string);
    procedure Clear;
    procedure Finish;
    procedure SetCookie(const Name, Value: string; Days: Integer; HttpOnly: Boolean);
    procedure SendFile(const Name: string);
    procedure Flush;
    property Status: string;
    property ContentType: string;
    { write-only }
    property Cookies[const Name: string]: string;
    { write-only }
    property Expires: Integer;
  end;

  TPspServer = class
  public
    function HTMLEncode(const S: string): string;
    function URLEncode(const S: string): string;
    function URLDecode(const S: string): string;
    function UploadExists(const Name: string): Boolean;
    function DeleteUpload(const Name: string): Boolean;
    function UploadCount: Integer;
    function UploadName(Index: Integer): string;
    function UploadKind(const Name: string): string;
    function UploadImageWidth(const Name: string): Integer;
    function UploadImageHeight(const Name: string): Integer;
    function ResizeUpload(const Source, Name: string; MaxWidth, MaxHeight: Integer): Boolean;
    function ResizeUploadCropped(const Source, Name: string; MaxWidth, MaxHeight: Integer): Boolean;
    function RateLimit(const Key: string; Max, Seconds: Integer): Boolean;
    function RateRetryAfter(const Key: string): Integer;
    procedure RateClear(const Key: string);
    procedure Route(const Pattern, Page: string);
    function SendMail(const ToAddr, Subject, Body: string): Boolean;
    function MailEnabled: Boolean;
    function PublicUrl: string;
    function RandomToken: string;
    function TokenHash(const Token: string): string;
  end;

  TPspSession = class
  public
    procedure Abandon;
    procedure Regenerate;
    function CheckCsrf(const Value: string): Boolean;
    { the default property: Session['name'] }
    property Value[const Name: string]: Variant; default;
    { read-only }
    property SessionID: string;
    { read-only }
    property CsrfToken: string;
    property Timeout: Integer;
  end;

  TPspApplication = class
  public
    procedure Lock;
    procedure Unlock;
    { the default property: Application['name'] }
    property Contents[const Name: string]: Variant; default;
  end;

  { What DB.Query returns: the methods of DB on one statement of its own. }
  TPspQuery = class
  public
    procedure Param(const Name: string; const V: Variant);
    procedure ParamNull(const Name: string);
    function Execute: Integer;
    function EOF: Boolean;
    procedure Next;
    function Field(const Name: string): string;
    function FieldIsNull(const Name: string): Boolean;
    function FieldInt(const Name: string): Integer;
    function FieldFloat(const Name: string): Double;
    function FieldCount: Integer;
    function FieldName(Index: Integer): string;
    procedure Close;
  end;

  TPspDB = class
  public
    function Query(const Conn, SQL: string): TPspQuery;
    function LastId(const Conn: string): Integer;
    procedure Prepare(const Conn, SQL: string);
    procedure Param(const Name: string; const V: Variant);
    procedure ParamNull(const Name: string);
    function Execute: Integer;
    function EOF: Boolean;
    procedure Next;
    function Field(const Name: string): string;
    function FieldIsNull(const Name: string): Boolean;
    function FieldInt(const Name: string): Integer;
    function FieldFloat(const Name: string): Double;
    function FieldCount: Integer;
    function FieldName(Index: Integer): string;
    procedure BeginTransaction(const Conn: string);
    procedure Commit(const Conn: string);
    procedure Rollback(const Conn: string);
  end;

var
  Request: TPspRequest;
  Response: TPspResponse;
  Server: TPspServer;
  Session: TPspSession;
  Application: TPspApplication;
  DB: TPspDB;

{ What <%= expression %> becomes: Write(expression). }
procedure Write(const V: Variant);
function Now: Double;
function Date: Double;
function FormatDateTime(const Fmt: string; D: Double): string;
function FormatFloat(const Fmt: string; X: Double): string;
function ParseDateTime(const Fmt, S: string): Double;
function Utf8Length(const S: string): Integer;
function Utf8Copy(const S: string; Index, Count: Integer): string;
function RandomToken: string;
function PasswordHash(const Password: string): string;
function PasswordCheck(const Password, Stored: string): Boolean;
function Flash(const Name: string): string;
procedure SetFlash(const Name, Value: string);
function RandomNumber(Max: Integer): Integer;
function FormatNumber(X: Double; Decimals: Integer; const DecSep, ThouSep: string): string;
function FormatMoney(Cents: Integer; const DecSep, ThouSep: string): string;
function UrlSlug(const S: string): string;
function OnlyChars(const S, Allowed: string): Boolean;
function IsDigits(const S: string): Boolean;
function IsEmail(const S: string): Boolean;
function IsDate(const Fmt, S: string): Boolean;

implementation

end.
