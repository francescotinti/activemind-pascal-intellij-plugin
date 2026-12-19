{
  What a Pascal Server Page can name without declaring it: the objects, the date types and the functions the
  server gives every page.

  Transcribed from the server's own lists — motore/src/main/pascal/pspengine.pas (RequestMembers,
  ResponseMembers, ServerMembers, FreeFunctions, SessionMembers, ApplicationMembers, StatementMembers,
  DbOnlyMembers) and pspdate.pas (FreeNames, MethodNames, AddField) — at server commit 13c99c6 (2026-12-19),
  the interpreter written in Blaise (branch main). The names are the server's; the signatures are the
  manual's (doc/en/MANUAL.md) and Blaise's DateUtils. This file is a description in Pascal syntax for the
  editor: it is never compiled, and it uses forms a page may not (a class with no body of its own, methods
  in a record, Variant for "a value of more than one type"). The server is the authority; when its API
  changes, this file follows (PspServerApiTest compares the two when PSP_SERVER_SOURCE is set).

  Of the class names only TPspQuery is a type a page can name; the others stand for the objects.

  Not here, because they are not the server's but each site's: the objects a site adds with pspbean, and
  what before.psp declares.
}
unit PspServerApi;

interface

type
  { The distance from universal time. }
  TTimeZoneOffset = record
    TotalSeconds: Integer;
    function Hours: Integer;
    function Minutes: Integer;
    { '+01:00', 'Z' }
    function ToString: string;
  end;

  { A calendar day, with no time. }
  TDate = record
    Year, Month, Day: Integer;
    { 1 = Monday .. 7 = Sunday }
    function DayOfWeek: Integer;
    function IsLeapYear: Boolean;
    function DaysInMonth: Integer;
    { '2026-12-19' }
    function ToString: string;
  end;

  { A time of day. }
  TTime = record
    Hour, Minute, Second, Nanosecond: Integer;
    { '18:05:00' }
    function ToString: string;
    function ToStringNano: string;
  end;

  { Day and time, with no time zone. }
  TDateTime = record
    Date: TDate;
    Time: TTime;
    { '2026-12-19T18:05:00' }
    function ToString: string;
  end;

  { A span of time, possibly negative. }
  TDuration = record
    Nanoseconds: Int64;
    function TotalSeconds: Int64;
    function TotalMilliseconds: Int64;
    function TotalMinutes: Int64;
    function TotalHours: Int64;
    function TotalDays: Int64;
    function IsNegative: Boolean;
    function Abs: TDuration;
    { 'PT3H25M10S' }
    function ToString: string;
  end;

  { An exact point in time, in universal time: nanoseconds since 1970. }
  TInstant = record
    Nanoseconds: Int64;
    function ToUtcDateTime: TDateTime;
    function ToLocalDateTime(Offset: TTimeZoneOffset): TDateTime;
    function ToUnixSeconds: Int64;
    function ToUnixMillis: Int64;
    { '2026-12-19T17:05:00Z' }
    function ToString: string;
    function ToStringOffset(Offset: TTimeZoneOffset): string;
    function Subtract(Other: TInstant): TDuration;
    function AddDuration(D: TDuration): TInstant;
    function SubtractDuration(D: TDuration): TInstant;
    function IsAfter(Other: TInstant): Boolean;
    function IsBefore(Other: TInstant): Boolean;
    function Equals(Other: TInstant): Boolean;
  end;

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
    { recognised, and an error when called: not in this version of the server yet }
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
    { V: a text, a number, a boolean, a TDate, a TTime, a TDateTime or a TInstant }
    procedure Param(const Name: string; const V: Variant);
    procedure ParamNull(const Name: string);
    function Execute: Integer;
    function EOF: Boolean;
    procedure Next;
    function Field(const Name: string): string;
    function FieldIsNull(const Name: string): Boolean;
    function FieldInt(const Name: string): Integer;
    function FieldFloat(const Name: string): Double;
    function FieldDate(const Name: string): TDate;
    function FieldTime(const Name: string): TTime;
    function FieldDateTime(const Name: string): TDateTime;
    function FieldInstant(const Name: string): TInstant;
    function FieldCount: Integer;
    function FieldName(Index: Integer): string;
    procedure Close;
  end;

  TPspDB = class
  public
    function Query(const Conn, SQL: string): TPspQuery;
    function LastId(const Conn: string): Integer;
    procedure Prepare(const Conn, SQL: string);
    { V: a text, a number, a boolean, a TDate, a TTime, a TDateTime or a TInstant }
    procedure Param(const Name: string; const V: Variant);
    procedure ParamNull(const Name: string);
    function Execute: Integer;
    function EOF: Boolean;
    procedure Next;
    function Field(const Name: string): string;
    function FieldIsNull(const Name: string): Boolean;
    function FieldInt(const Name: string): Integer;
    function FieldFloat(const Name: string): Double;
    function FieldDate(const Name: string): TDate;
    function FieldTime(const Name: string): TTime;
    function FieldDateTime(const Name: string): TDateTime;
    function FieldInstant(const Name: string): TInstant;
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

{ Value: a TDate, a TTime or a TDateTime }
function FormatDateTime(const Fmt: string; const Value: Variant): string;
function FormatFloat(const Fmt: string; X: Double): string;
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

{ Dates and times: Blaise's DateUtils, as the server gives it to a page. }
function MakeDate(Year, Month, Day: Integer): TDate;
function MakeTime(Hour, Minute, Second: Integer): TTime;
function MakeTimeNano(Hour, Minute, Second, Nanosecond: Integer): TTime;
function MakeDateTime(ADate: TDate; ATime: TTime): TDateTime;
function MakeDurationSeconds(Seconds: Int64): TDuration;
function MakeDurationMillis(Millis: Int64): TDuration;
function MakeDurationNanos(Nanos: Int64): TDuration;
function MakeInstantUnix(Seconds: Int64): TInstant;
function MakeInstantUnixMillis(Millis: Int64): TInstant;
function MakeInstantUtc(ADate: TDate; ATime: TTime): TInstant;
function MakeInstantLocal(ADate: TDate; ATime: TTime; Offset: TTimeZoneOffset): TInstant;
function MakeOffset(Hours, Minutes: Integer): TTimeZoneOffset;
function InstantNow: TInstant;
function LocalNow(Offset: TTimeZoneOffset): TDateTime;
function SystemOffset: TTimeZoneOffset;
{ ISO 8601 only; they do not check that the date exists: IsDate does }
function ParseDate(const S: string): TDate;
function ParseTime(const S: string): TTime;
function ParseDateTime(const S: string): TDateTime;
function ParseInstant(const S: string): TInstant;
function ParseDuration(const S: string): TDuration;
function ParseOffset(const S: string): TTimeZoneOffset;
function DateAddDays(D: TDate; Days: Integer): TDate;
function DateAddMonths(D: TDate; Months: Integer): TDate;
function DateAddYears(D: TDate; Years: Integer): TDate;
function DateDiffDays(A, B: TDate): Integer;
function DateEquals(A, B: TDate): Boolean;
function DateBefore(A, B: TDate): Boolean;
function DateAfter(A, B: TDate): Boolean;
function DurationAdd(A, B: TDuration): TDuration;
function DurationSubtract(A, B: TDuration): TDuration;
function DurationNegate(D: TDuration): TDuration;
function IsLeapYear(Year: Integer): Boolean;
function DaysInMonth(Year, Month: Integer): Integer;
function DayOfWeek(D: TDate): Integer;
{ The server's own checks: the text is exactly a date ('2026-12-19'), a time, a date and time, and it exists }
function IsDate(const S: string): Boolean;
function IsTime(const S: string): Boolean;
function IsDateTime(const S: string): Boolean;
function IsValidDate(D: TDate): Boolean;
function IsValidTime(T: TTime): Boolean;
function IsValidDateTime(M: TDateTime): Boolean;

implementation

end.
